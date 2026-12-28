package org.jellyfin.mobile.player.ui

import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.appcompat.app.AlertDialog
import android.widget.Button
import android.widget.ImageButton
import android.widget.Toast
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.descendants
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.media3.ui.PlayerControlView
import androidx.media3.ui.PlayerView
import coil3.ImageLoader
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.AppPreferences
import org.jellyfin.mobile.databinding.DialogStillWatchingBinding
import org.jellyfin.mobile.databinding.ExoPlayerControlViewBinding
import org.jellyfin.mobile.databinding.FragmentPlayerBinding
import org.jellyfin.mobile.player.PlayerException
import org.jellyfin.mobile.player.PlayerViewModel
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.jellyfin.mobile.player.interaction.ServerMessage
import org.jellyfin.mobile.player.interaction.PlayerWebPreferences
import org.jellyfin.mobile.player.queue.ZapKind
import org.jellyfin.mobile.player.queue.channelLabel
import org.jellyfin.mobile.player.queue.episodeLabel
import org.jellyfin.mobile.player.queue.minutesLeft
import org.jellyfin.mobile.webapp.TvPlugins
import org.jellyfin.mobile.player.queue.isChannelEpisode
import org.jellyfin.mobile.player.queue.seasonTitle
import org.jellyfin.mobile.player.queue.zapKind
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.mobile.player.ui.playermenuhelper.PlayerMenuHelper
import org.jellyfin.mobile.utils.AndroidVersion
import org.jellyfin.mobile.utils.BackPressInterceptor
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.Constants.DEFAULT_CONTROLS_TIMEOUT_MS
import org.jellyfin.mobile.utils.blockWebViewFocus
import org.jellyfin.mobile.utils.extensions.getParcelableCompat
import org.jellyfin.mobile.utils.extensions.keepScreenOn
import org.jellyfin.mobile.utils.toast
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.MediaStream
import org.koin.android.ext.android.inject
import timber.log.Timber
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Date
import java.util.UUID
import kotlin.math.max

@Suppress("TooManyFunctions")
class PlayerFragment : Fragment(), BackPressInterceptor {
    private val appPreferences: AppPreferences by inject()
    private val viewModel: PlayerViewModel by viewModels()
    private var _playerBinding: FragmentPlayerBinding? = null
    private val playerBinding: FragmentPlayerBinding get() = _playerBinding!!
    private val playerView: PlayerView get() = playerBinding.playerView
    private val playerOverlay: View get() = playerBinding.playerOverlay
    private val loadingIndicator: View get() = playerBinding.loadingIndicator
    private var _playerControlsBinding: ExoPlayerControlViewBinding? = null
    private val playerControlsBinding: ExoPlayerControlViewBinding get() = _playerControlsBinding!!
    private val playerControlsView: View get() = playerControlsBinding.root
    private val toolbar: Toolbar get() = playerControlsBinding.toolbar
    private var playerMenus: PlayerMenus? = null
    private var seekPill: SeekPill? = null
    private var bell: PlayerBell? = null
    private var notificationPanel: NotificationPanel? = null
    private val imageLoader: ImageLoader by inject()
    private var liveBadge: View? = null
    private val liveProgram = LiveProgram()
    private var liveProgramJob: Job? = null
    private var restoreWebViewFocus: () -> Unit = {}

    private lateinit var playerFullscreenHelper: PlayerFullscreenHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val window = requireActivity().window
        playerFullscreenHelper = PlayerFullscreenHelper(window)

        // Observe ViewModel
        viewModel.player.observe(this) { player ->
            // En groupe, les boutons et la barre de lecture passent par la page
            playerView.player = viewModel.userPlayer
            // Automatically close fragment
            if (player == null) {
                parentFragmentManager.popBackStack()
            }
        }
        viewModel.playerState.observe(this) { playerState ->
            val isPlaying = viewModel.playerOrNull?.isPlaying == true
            requireActivity().window.keepScreenOn = isPlaying
            if (playerState == Player.STATE_READY) startedItemId = viewModel.queueManager.currentMediaSource.value?.itemId
            updateLoadingScreen(playerState == Player.STATE_BUFFERING)
        }
        viewModel.askStillWatching.observe(this) { ask ->
            if (ask) showStillWatching()
        }
        viewModel.channelLost.observe(this) { lost ->
            if (lost && channelLostDialog?.isShowing != true) showChannelLost()
        }
        viewModel.switching.observe(this) { active ->
            // Un nouveau chargement repart de zéro, phrase comprise
            if (active) waitShown = false
            updateLoadingScreen(viewModel.playerOrNull?.playbackState == Player.STATE_BUFFERING)
        }
        viewModel.waitingForServer.observe(this) { waiting ->
            playerBinding.serverWaitingMessage.isVisible = waiting
        }
        viewModel.serverMessage.observe(this) { message ->
            if (message == null) return@observe
            viewModel.onServerMessageShown()
            showServerMessage(message)
        }
        viewModel.decoderType.observe(this) { type ->
            playerMenus?.updatedSelectedDecoder(type)
        }
        viewModel.error.observe(this) { message ->
            val safeMessage = message.ifEmpty { requireContext().getString(R.string.player_error_unspecific_exception) }
            requireContext().toast(safeMessage, Toast.LENGTH_LONG)
        }
        viewModel.queueManager.currentMediaSource.observe(this) { mediaSource ->
            // Update title and player menus
            playerControlsBinding.playerTitle.text = mediaSource.getName(requireContext())
            playerControlsBinding.mediaInfoText.text = mediaSource.item?.let { item ->
                mediaInfoLine(item.productionYear, rating = item.officialRating)
            }.orEmpty()
            liveBadge?.isVisible = isLiveChannel(mediaSource.item)
            // En direct, ces durées sont celles du tampon (00:07 / 00:16) : elles ne disent rien
            playerControlsBinding.exoPosition.isInvisible = isLiveChannel(mediaSource.item)
            playerControlsBinding.exoDuration.isInvisible = isLiveChannel(mediaSource.item)
            liveProgram.reset(mediaSource.item?.currentProgram)
            playerMenus?.onQueueItemChanged(
                mediaSource,
                viewModel.queueManager.hasPrevious(),
                viewModel.queueManager.hasNext(),
                viewModel.queueManager.zapKind,
            )
            // TV build: la liste ouverte suit la lecture, « en cours » passe sur le nouvel épisode
            val listOpen = playerMenus?.isEpisodeListShowing == true
            if (listOpen && mediaSource.itemId != listedCurrentId) refreshList?.invoke()
        }

        // TV build: the list arrives after the video, the previous, next and list buttons follow
        viewModel.queueCompleted.observe(this) {
            val mediaSource = viewModel.queueManager.getCurrentMediaSourceOrNull() ?: return@observe
            playerMenus?.onQueueChanged(
                mediaSource,
                viewModel.queueManager.hasPrevious(),
                viewModel.queueManager.hasNext(),
                viewModel.queueManager.zapKind,
            )
        }

        // Handle fragment arguments, extract playback options and start playback
        lifecycleScope.launch {
            val context = requireContext()
            val playOptions = requireArguments().getParcelableCompat<PlayOptions>(Constants.EXTRA_MEDIA_PLAY_OPTIONS)
            val preferences = requireArguments().getParcelableCompat<PlayerWebPreferences>(Constants.EXTRA_WEB_PREFERENCES)
            val error = when (playOptions) {
                null -> PlayerException.InvalidPlayOptions()
                else -> viewModel.queueManager.initializePlaybackQueue(playOptions, preferences, appPreferences.playerBitrate)
            }
            if (error != null) {
                context.toast(error.messageRes)
                // TV build: leave the black player screen, the released player closes the fragment
                viewModel.stop()
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _playerBinding = FragmentPlayerBinding.inflate(layoutInflater)
        _playerControlsBinding = ExoPlayerControlViewBinding.bind(playerBinding.root.findViewById(R.id.player_controls))
        playerBinding.playerView.subtitleView?.applyTvStyle()
        return playerBinding.root
    }

    private var stillWatchingDialog: AlertDialog? = null
    private var channelLostDialog: AlertDialog? = null

    private val hideServerMessage = Runnable { _playerBinding?.serverMessage?.isVisible = false }

    /** TV build: shown over the video without taking the focus, a newer message replaces the previous one */
    private fun showServerMessage(message: ServerMessage) {
        val view = _playerBinding?.serverMessage ?: return
        view.removeCallbacks(hideServerMessage)
        view.text = message.text
        view.isVisible = true
        view.postDelayed(hideServerMessage, message.durationMs)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Insets handling
        ViewCompat.setOnApplyWindowInsetsListener(playerBinding.root) { _, insets ->
            playerFullscreenHelper.onWindowInsetsChanged(insets)

            val systemInsets = when {
                AndroidVersion.isAtLeastR -> insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())
                else -> insets.getInsets(WindowInsetsCompat.Type.systemBars())
            }
            if (playerFullscreenHelper.isFullscreen) {
                playerView.setPadding(0)
                playerControlsView.updatePadding(
                    left = max(insets.displayCutout?.safeInsetLeft ?: 0, systemInsets.left),
                    top = max(insets.displayCutout?.safeInsetTop ?: 0, systemInsets.top),
                    right = max(insets.displayCutout?.safeInsetRight ?: 0, systemInsets.right),
                    bottom = max(insets.displayCutout?.safeInsetBottom ?: 0, systemInsets.bottom),
                )
            } else {
                playerView.updatePadding(
                    left = systemInsets.left,
                    top = systemInsets.top,
                    right = systemInsets.right,
                    bottom = systemInsets.bottom,
                )
                playerControlsView.setPadding(0) // Padding is handled by PlayerView
            }
            playerOverlay.updatePadding(
                left = systemInsets.left,
                top = systemInsets.top,
                right = systemInsets.right,
                bottom = systemInsets.bottom,
            )

            insets
        }

        // Handle toolbar back button
        toolbar.setNavigationOnClickListener { parentFragmentManager.popBackStack() }

        // Create playback menus
        playerMenus = PlayerMenus(this, playerBinding, playerControlsBinding)
        seekPill = SeekPill(playerBinding.seekPill)
        liveBadge = playerControlsBinding.liveBadge
        setUpBell()

        // Set controller timeout
        suppressControllerAutoHide(false)

        // Disable controller animations
        playerView.setControllerAnimationEnabled(false)

        // TV build: keep the subtitles above the controls while they are shown
        playerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { visibility ->
                playerMenus?.onControlsVisibilityChanged(visibility == View.VISIBLE)
                placeOverlays(visibility == View.VISIBLE)
                if (visibility == View.VISIBLE) {
                    bell?.refresh(SystemClock.elapsedRealtime())
                    playerControlsBinding.groupIndicator.isVisible = viewModel.isInGroup
                }
            },
        )

        showEndTime()
        setUpRemoteFocus()
        // TV build: take the focus away from the WebView kept behind
        restoreWebViewFocus = requireActivity().blockWebViewFocus()
        playerView.post { playerView.requestFocus() }
    }

    /** TV build: OK sur la cloche ouvre les nouveautés, une ligne choisie quitte le lecteur pour la fiche. */
    private fun setUpBell() {
        // NotifySync désactivé sur cette télé : la cloche reste masquée
        if (!TvPlugins.isEnabled(requireContext(), "NotifySync")) return
        bell = PlayerBell(
            playerControlsBinding.notificationsBell,
            playerControlsBinding.notificationsBadge,
            viewLifecycleOwner.lifecycleScope,
            viewModel::loadUnseenNotifications,
        ).also { it.refresh(SystemClock.elapsedRealtime()) }
        val host = NotificationPanelHost(
            load = viewModel::loadNotifications,
            send = viewModel::sendNotificationAction,
            serverUrl = { viewModel.serverUrl },
            onCount = { count -> bell?.show(count) },
            onOpen = { itemId ->
                viewModel.openDetails(itemId)
                // Fermeture normale : la position est enregistrée comme avec le bouton retour
                parentFragmentManager.popBackStack()
            },
            onDismiss = {
                if (_playerBinding != null) {
                    suppressControllerAutoHide(false)
                    onPopupDismissed()
                }
            },
        )
        val panel = NotificationPanel(viewLifecycleOwner.lifecycleScope, imageLoader, host)
        notificationPanel = panel
        playerControlsBinding.notificationsBell.setOnClickListener { bellView ->
            suppressControllerAutoHide(true)
            panel.show(bellView)
        }
    }

    private fun setUpRemoteFocus() {
        // TV build: the current time is framed while the time bar holds the remote focus
        playerControlsBinding.exoProgress.setOnFocusChangeListener { _, focused ->
            _playerControlsBinding?.exoPosition?.isActivated = focused
        }
        // TV build: every button can take the remote focus
        val views = (playerControlsView as ViewGroup).descendants + (playerOverlay as ViewGroup).descendants
        views.filter { it is ImageButton || it is Button }.forEach { it.isFocusable = true }
        // TV build: the back arrow looks like the other buttons and the header icons of the theme,
        // a white disc with a black icon when focused
        toolbar.descendants.filterIsInstance<ImageButton>().firstOrNull()?.apply {
            // Created by the toolbar without an id, the next episode card sends the selection to it
            id = R.id.player_back_button
            setBackgroundResource(R.drawable.player_button_background)
            imageTintList = ContextCompat.getColorStateList(context, R.color.player_button_content)
            // La cloche est à sa droite
            nextFocusRightId = R.id.notifications_bell
            playerControlsBinding.notificationsBell.nextFocusLeftId = R.id.player_back_button
            val size = resources.getDimensionPixelSize(R.dimen.player_button_size)
            minimumWidth = size
            layoutParams = (layoutParams as Toolbar.LayoutParams).also { params ->
                params.width = size
                params.height = size
                params.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
        }
        playerView.isFocusable = true
        playerView.isFocusableInTouchMode = true
        playerView.viewTreeObserver.addOnGlobalFocusChangeListener(backArrowReturn)
    }

    // TV build: from the back arrow or the bell, down goes back to the button the selection came from
    private var rowOriginId: Int? = null
    private val backArrowReturn = ViewTreeObserver.OnGlobalFocusChangeListener { from, to ->
        if (to != null && isTopBarButton(to)) {
            if (from != null && !isTopBarButton(from)) rowOriginId = from.id
            to.nextFocusDownId = focusBelowBackArrow(rowOriginId)
        }
    }

    private fun isTopBarButton(view: View) =
        view.id == R.id.notifications_bell || view.parent === _playerControlsBinding?.toolbar

    /**
     * TV build: time at which the video ends, or on a live channel the programme being shown,
     * refreshed with the progress of the controls.
     */
    private fun showEndTime() {
        val controlView = playerControlsView.parent as? PlayerControlView ?: return
        controlView.setProgressUpdateListener { position, _ ->
            val controls = _playerControlsBinding ?: return@setProgressUpdateListener
            val source = viewModel.mediaSourceOrNull
            if (source != null && isLiveChannel(source.item)) {
                showLiveProgram(controls, source.itemId)
                return@setProgressUpdateListener
            }
            val endTime = viewModel.playerOrNull?.let { player ->
                playbackEndTime(System.currentTimeMillis(), position, player.duration, player.playbackParameters.speed)
            }
            controls.endsAtText.text = endTime?.let {
                getString(R.string.player_ends_at, DateFormat.getTimeFormat(controls.root.context).format(Date(it)))
            }.orEmpty()
        }
    }

    private fun showLiveProgram(controls: ExoPlayerControlViewBinding, channelId: UUID) {
        val now = LocalDateTime.now()
        val timeFormat = DateFormat.getTimeFormat(controls.root.context)
        controls.endsAtText.text = liveProgram.line(now) { time ->
            timeFormat.format(Date.from(time.atZone(ZoneId.systemDefault()).toInstant()))
        }
        controls.exoProgress.showProgram(liveProgram.progress(now))
        if (liveProgramJob?.isActive == true || !liveProgram.shouldRefresh(now, SystemClock.elapsedRealtime())) return
        liveProgramJob = lifecycleScope.launch {
            val current = viewModel.loadCurrentProgram(channelId)
            // La chaîne a pu changer pendant la demande
            if (viewModel.mediaSourceOrNull?.itemId == channelId) liveProgram.update(current)
        }
    }

    override fun onResume() {
        super.onResume()

        // When returning from another app, fullscreen mode has to be set again
        playerFullscreenHelper.enableFullscreen()

        // If playback ended while the app was in the background, return to the main app
        if (viewModel.playerOrNull == null) {
            parentFragmentManager.popBackStack()
        }
    }

    /**
     * If true, the player controls will show indefinitely
     */
    fun suppressControllerAutoHide(suppress: Boolean) {
        playerView.controllerShowTimeoutMs = if (suppress) -1 else DEFAULT_CONTROLS_TIMEOUT_MS
    }

    fun onPreviousChapter() = viewModel.previousChapter()

    fun onNextChapter() = viewModel.nextChapter()

    /**
     * @param callback called if track selection was successful and UI needs to be updated
     */
    fun onAudioTrackSelected(index: Int, callback: TrackSelectionCallback): Job = lifecycleScope.launch {
        if (viewModel.trackSelectionHelper.selectAudioTrack(index)) {
            callback.onTrackSelected(true)
        }
    }

    /**
     * @param callback called if track selection was successful and UI needs to be updated
     */
    fun onSubtitleSelected(index: Int, callback: TrackSelectionCallback): Job = lifecycleScope.launch {
        if (viewModel.trackSelectionHelper.selectSubtitleTrack(index)) {
            callback.onTrackSelected(true)
        }
    }

    /**
     * Toggle subtitles, selecting the first by [MediaStream.index] if there are multiple.
     *
     * @return true if subtitles are enabled now, false if not
     */
    fun toggleSubtitles(callback: TrackSelectionCallback) = lifecycleScope.launch {
        callback.onTrackSelected(viewModel.trackSelectionHelper.toggleSubtitles())
    }

    fun onBitrateChanged(bitrate: Int?, callback: TrackSelectionCallback) = lifecycleScope.launch {
        callback.onTrackSelected(viewModel.changeBitrate(bitrate))
    }

    /**
     * @return true if the playback speed was changed
     */
    fun onSpeedSelected(speed: Float): Boolean {
        return viewModel.setPlaybackSpeed(speed)
    }

    fun onDecoderSelected(type: DecoderType) {
        viewModel.updateDecoderType(type)
    }

    private var episodesJob: Job? = null

    // TV build: de quoi redessiner la liste ouverte quand la vidéo change
    private var listedCurrentId: UUID? = null
    private var refreshList: (() -> Unit)? = null

    /** TV build: episodes of the season, the one being played is selected when the list opens. */
    fun onShowEpisodes() {
        if (episodesJob?.isActive == true || playerMenus?.isMenuShowing == true) return
        suppressControllerAutoHide(true)
        episodesJob = lifecycleScope.launch {
            val episodes = viewModel.queueManager.getSeasonEpisodes()
            val context = context ?: return@launch
            if (episodes.isEmpty()) {
                context.toast(R.string.player_episodes_unavailable)
                suppressControllerAutoHide(false)
                return@launch
            }
            val seasons = viewModel.queueManager.getSeasons()
            showEpisodeList(episodes, seasons, viewModel.queueManager.currentSeasonIndex(seasons))
        }
    }

    /** « Vu » écrit en toutes lettres (la coche veut dire « choisi » ailleurs), ou ce qu'il reste à voir. */
    private fun episodeNote(episode: BaseItemDto): String {
        if (episode.userData?.played == true) return getString(R.string.player_episode_watched)
        val left = minutesLeft(episode.userData?.playbackPositionTicks, episode.runTimeTicks) ?: return ""
        return resources.getQuantityString(R.plurals.player_episode_minutes_left, left, left)
    }

    /** TV build: [episodes] of the season at [season] in [seasons], left and right show the other seasons. */
    private fun showEpisodeList(episodes: List<BaseItemDto>, seasons: List<BaseItemDto>, season: Int) {
        val currentId = (viewModel.queueManager.getCurrentMediaSourceOrNull() as? RemoteJellyfinMediaSource)?.itemId
        val current = episodes.indexOfFirst { it.id == currentId }
        listedCurrentId = currentId
        refreshList = { showEpisodeList(episodes, seasons, season) }
        val kind = episodes.first().zapKind()
        val labels = episodes.map {
            when (kind) {
                ZapKind.LIVE -> channelLabel(it.channelNumber, it.name, it.currentProgram?.name)
                else -> episodeLabel(it.indexNumber, it.name)
            }
        }
        // A channel names its seasons in English, the number is enough to say it in the TV language
        val title = when (kind) {
            ZapKind.LIVE -> getString(R.string.player_channels)
            ZapKind.REPLAY -> getString(R.string.player_programs)
            null -> episodes.first().run { parentIndexNumber?.takeIf { it > 0 && isChannelEpisode() } }
                ?.let { getString(R.string.player_season, it) }
                ?: episodes.first().seasonName
                ?: getString(R.string.player_episodes)
        }
        val switchSeason: ((Int) -> Unit)? = if (season >= 0 && seasons.size > 1) {
            { step -> onSwitchSeason(seasons, season + step) }
        } else {
            null
        }
        playerMenus?.showEpisodes(
            title = seasonTitle(title, season, seasons.size),
            labels = labels,
            notes = episodes.map { if (kind == ZapKind.LIVE) "" else episodeNote(it) },
            current = current,
            onSide = switchSeason,
        ) { index -> if (index != current) viewModel.playEpisode(episodes[index], episodes) }
    }

    private fun onSwitchSeason(seasons: List<BaseItemDto>, target: Int) {
        val wanted = seasons.getOrNull(target) ?: return
        if (episodesJob?.isActive == true) return
        episodesJob = lifecycleScope.launch {
            val episodes = viewModel.queueManager.getEpisodesOf(wanted)
            // Menu closed while the server was answering: it does not come back
            if (playerMenus?.isMenuShowing != true) return@launch
            if (episodes.isEmpty()) {
                context?.toast(R.string.player_episodes_unavailable)
            } else {
                showEpisodeList(episodes, seasons, target)
            }
        }
    }

    fun onSkipToPrevious() {
        viewModel.skipToPrevious()
    }

    fun onSkipToNext() {
        viewModel.skipToNext()
    }

    fun onSkipMediaSegment(mediaSegmentDto: MediaSegmentDto?) {
        viewModel.skipMediaSegment(mediaSegmentDto)
    }

    fun onPopupDismissed() {
        if (!AndroidVersion.isAtLeastR) {
            playerFullscreenHelper.enableFullscreen()
        }
    }

    /** TV build: the subtitles and the next episode card move out of the way of what is shown. */
    fun updateOverlayPlacement() = placeOverlays(_playerBinding?.playerView?.isControllerFullyVisible == true)

    private fun placeOverlays(controlsShown: Boolean) {
        val binding = _playerBinding ?: return
        if (controlsShown) seekPill?.hide()
        val screenHeight = binding.playerView.height
        val skipButtonShown = binding.skipSegmentButton.isVisible && screenHeight > 0
        val skipButtonTop = resources.getDimension(R.dimen.player_skip_button_margin_bottom) +
            resources.getDimension(R.dimen.player_skip_button_height) +
            resources.getDimension(R.dimen.player_skip_button_subtitle_gap)
        binding.playerView.subtitleView?.setBottomPaddingFraction(
            subtitleBottomPadding(
                controlsShown = controlsShown,
                nextUpShown = playerMenus?.isNextUpShown == true,
                skipButtonTop = if (skipButtonShown) skipButtonTop / screenHeight else 0f,
            ),
        )
        binding.placeNextUpCard(controlsShown)
        binding.placeRemoteFocus()
    }

    /**
     * TV build: back first closes the next episode card, the playback information or the controls,
     * then leaves the player.
     */
    override fun onInterceptBackPressed(): Boolean {
        if (_playerBinding == null) return false
        // Retour pendant le chargement de la liste : elle ne s'ouvre pas
        if (episodesJob?.isActive == true) {
            episodesJob?.cancel()
            suppressControllerAutoHide(false)
        }
        return closePlayerOverlay(
            dismissNextUp = { playerMenus?.dismissNextUp() == true },
            dismissPlaybackInfo = { playerMenus?.dismissPlaybackInfo() == true },
            hideControls = {
                playerView.isControllerFullyVisible.also { shown -> if (shown) playerView.hideController() }
            },
        )
    }

    /**
     * TV build: skip with the same steps as the web player, and make next / previous change the episode.
     * With the controls hidden, left and right skip at once without bringing them back.
     */
    fun onRemoteKey(event: KeyEvent): Boolean {
        viewModel.onRemoteKey()
        val action = remoteAction(event.keyCode) ?: return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (action) {
                PlayerKeyAction.REWIND -> skipAndPreview(viewModel::rewind)
                PlayerKeyAction.FAST_FORWARD -> skipAndPreview(viewModel::fastForward)
                PlayerKeyAction.NEXT -> changeEpisode(event, viewModel::skipToNext)
                PlayerKeyAction.PREVIOUS -> changeEpisode(event, viewModel::skipToPrevious)
                PlayerKeyAction.QUIET_REWIND -> {
                    viewModel.rewind()
                    seekPill?.show(-viewModel.skipBackMs, pillPosition())
                }
                PlayerKeyAction.QUIET_FAST_FORWARD -> {
                    viewModel.fastForward()
                    seekPill?.show(viewModel.skipForwardMs, pillPosition())
                }
                PlayerKeyAction.TOGGLE_PAUSE -> togglePause(event)
            }
        }
        return true
    }

    private fun pillPosition(): Long? =
        (viewModel.playerOrNull?.currentPosition ?: 0).takeUnless { isLiveChannel(viewModel.mediaSourceOrNull?.item) }

    private fun remoteAction(keyCode: Int): PlayerKeyAction? {
        val binding = _playerBinding ?: return null
        val controls = _playerControlsBinding ?: return null
        val controlsShown = playerView.isControllerFullyVisible
        // Les flèches restent à la carte « Épisode suivant » quand elle est sélectionnée. Sur « Passer », Gauche et
        // Droite avancent quand même : seul OK reste au bouton
        val arrowsFree = !controlsShown && !binding.nextUpCard.hasFocus()
        val quietSeek = arrowsFree && viewModel.playerOrNull?.isCurrentMediaItemSeekable == true
        val okFree = arrowsFree && !binding.skipSegmentButton.hasFocus()
        val timeBarFocused = controlsShown && controls.exoProgress.isFocused
        return playerKeyAction(keyCode, timeBarFocused, quietSeek, okPauses = okFree && viewModel.playerOrNull != null)
    }

    // TV build: le dernier épisode est fini, on attend une réponse avant de lancer le suivant
    private fun showStillWatching() {
        val question = DialogStillWatchingBinding.inflate(layoutInflater)
        val dialog = AlertDialog.Builder(requireContext())
            .setView(question.root)
            .setOnCancelListener { viewModel.stopWatching() }
            .create()
        question.stillWatchingContinue.setOnClickListener {
            dialog.dismiss()
            viewModel.continueWatching()
        }
        question.stillWatchingStop.setOnClickListener {
            dialog.dismiss()
            viewModel.stopWatching()
        }
        // Le fond est celui de la mise en page, pas celui d'Android
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        question.stillWatchingContinue.requestFocus()
        stillWatchingDialog = dialog
    }

    // TV build: le flux de la chaîne s'est arrêté, le lecteur reste et laisse le choix
    private fun showChannelLost() {
        val question = DialogStillWatchingBinding.inflate(layoutInflater)
        question.stillWatchingTitle.setText(R.string.player_channel_lost)
        question.stillWatchingContinue.setText(R.string.player_channel_retry)
        question.stillWatchingStop.setText(R.string.player_channel_leave)
        val dialog = AlertDialog.Builder(requireContext())
            .setView(question.root)
            .setOnCancelListener { viewModel.stopWatching() }
            .create()
        question.stillWatchingContinue.setOnClickListener {
            dialog.dismiss()
            viewModel.retryChannel()
        }
        question.stillWatchingStop.setOnClickListener {
            dialog.dismiss()
            viewModel.stopWatching()
        }
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        question.stillWatchingContinue.requestFocus()
        channelLostDialog = dialog
    }

    // TV build: OK met en pause (ou relance) du premier coup, et montre les commandes
    private fun togglePause(event: KeyEvent) {
        if (event.repeatCount > 0) return
        if (viewModel.playerOrNull?.playWhenReady == true) viewModel.userPause() else viewModel.userPlay()
        playerMenus?.showControls()
    }

    private fun skipAndPreview(skip: () -> Unit) {
        skip()
        playerMenus?.showControls()
        viewModel.playerOrNull?.let { player -> playerMenus?.previewSeek(player.currentPosition) }
    }

    private fun changeEpisode(event: KeyEvent, change: () -> Unit) {
        if (event.repeatCount == 0) change()
        playerMenus?.showControls()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Handler(Looper.getMainLooper()).post {
            if (!isAdded) return@post

            playerFullscreenHelper.enableFullscreen()
        }
    }

    /** TV build: rien la première seconde, puis le rond, puis au lancement une phrase après 5 s (voir [LoadingStages]) */
    private fun updateLoadingScreen(buffering: Boolean) {
        val loading = buffering || viewModel.switching.value == true
        // Une attente déjà en cours garde son compte à rebours, sinon chaque changement d'état le repousse
        if (loading && waitShown) return
        waitShown = loading
        loadingIndicator.removeCallbacks(showSpinner)
        loadingIndicator.removeCallbacks(showHint)
        // Un changement d'épisode ou de chaîne est une attente, même si la vidéo quittée joue encore
        if (!loading) {
            loadingIndicator.isVisible = false
            playerBinding.loadingHint.isVisible = false
            return
        }
        loadingIndicator.postDelayed(showSpinner, LoadingStages.SPINNER_DELAY_MS)
        loadingIndicator.postDelayed(showHint, LoadingStages.HINT_DELAY_MS)
    }

    private var waitShown = false

    private val showSpinner = Runnable { _playerBinding?.loadingIndicator?.isVisible = true }
    private val showHint = Runnable {
        val currentId = viewModel.queueManager.currentMediaSource.value?.itemId
        if (LoadingStages.isLaunching(currentId, startedItemId) || viewModel.switching.value == true) {
            _playerBinding?.loadingHint?.isVisible = true
        }
    }

    /** La dernière vidéo qui a commencé à jouer : une attente sur celle-ci est une coupure, pas un lancement */
    private var startedItemId: UUID? = null

    override fun onDestroyView() {
        _playerBinding?.loadingIndicator?.removeCallbacks(showSpinner)
        _playerBinding?.loadingIndicator?.removeCallbacks(showHint)
        waitShown = false
        _playerBinding?.serverMessage?.removeCallbacks(hideServerMessage)
        stillWatchingDialog?.dismiss()
        stillWatchingDialog = null
        channelLostDialog?.dismiss()
        channelLostDialog = null
        refreshList = null
        super.onDestroyView()
        restoreWebViewFocus()
        episodesJob?.cancel()
        liveProgramJob?.cancel()
        seekPill?.hide()
        seekPill = null
        bell = null
        notificationPanel?.dismiss()
        notificationPanel = null
        liveBadge = null
        playerMenus?.dismissMenu()

        playerView.viewTreeObserver.removeOnGlobalFocusChangeListener(backArrowReturn)

        // Detach player from PlayerView
        playerView.player = null

        // Set binding references to null
        _playerBinding = null
        _playerControlsBinding = null
        playerMenus = null
    }

    override fun onDestroy() {
        super.onDestroy()
        playerFullscreenHelper.disableFullscreen()
    }

    fun setPlayerMenuHelper(menuHelper: PlayerMenuHelper) {
        viewModel.setPlayerMenuHelper(menuHelper)
    }
}
