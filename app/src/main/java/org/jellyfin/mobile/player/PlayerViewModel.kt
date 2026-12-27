package org.jellyfin.mobile.player

import android.annotation.SuppressLint
import android.app.Application
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.core.content.getSystemService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.Clock
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.DefaultAnalyticsCollector
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.util.EventLogger
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.AppPreferences
import org.jellyfin.mobile.app.PLAYER_EVENT_CHANNEL
import org.jellyfin.mobile.player.deviceprofile.VideoRefusals
import org.jellyfin.mobile.player.interaction.PlayerEvent
import org.jellyfin.mobile.player.interaction.ServerMessage
import org.jellyfin.mobile.player.interaction.PlayerLifecycleObserver
import org.jellyfin.mobile.player.interaction.PlayerMediaSessionCallback
import org.jellyfin.mobile.player.interaction.PlayerNotificationHelper
import org.jellyfin.mobile.player.mediasegments.MediaSegmentAction
import org.jellyfin.mobile.player.mediasegments.MediaSegmentRepository
import org.jellyfin.mobile.player.queue.QueueManager
import org.jellyfin.mobile.player.queue.RememberTracks
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.mobile.player.ui.DecoderType
import org.jellyfin.mobile.player.ui.DisplayPreferences
import org.jellyfin.mobile.player.ui.PlayState
import org.jellyfin.mobile.player.ui.isLiveChannel
import org.jellyfin.mobile.player.ui.playermenuhelper.PlayerMenuHelper
import org.jellyfin.mobile.player.ui.Notification
import org.jellyfin.mobile.player.ui.NotificationAction
import org.jellyfin.mobile.player.ui.detailsScript
import org.jellyfin.mobile.player.ui.notifications
import org.jellyfin.mobile.player.ui.send
import org.jellyfin.mobile.player.ui.unseenCount
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.Constants.SUPPORTED_VIDEO_PLAYER_PLAYBACK_ACTIONS
import org.jellyfin.mobile.utils.applyDefaultAudioAttributes
import org.jellyfin.mobile.utils.applyDefaultLocalAudioAttributes
import org.jellyfin.mobile.utils.extensions.end
import org.jellyfin.mobile.utils.extensions.scaleInRange
import org.jellyfin.mobile.utils.extensions.start
import org.jellyfin.mobile.utils.extensions.width
import org.jellyfin.mobile.utils.getVolumeLevelPercent
import org.jellyfin.mobile.utils.getVolumeRange
import org.jellyfin.mobile.utils.logTracks
import org.jellyfin.mobile.utils.seekToOffset
import org.jellyfin.mobile.webapp.WebappFunctionChannel
import org.jellyfin.mobile.utils.setPlaybackState
import org.jellyfin.mobile.utils.toMediaMetadata
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.displayPreferencesApi
import org.jellyfin.sdk.api.client.extensions.hlsSegmentApi
import org.jellyfin.sdk.api.client.extensions.playStateApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.api.operations.DisplayPreferencesApi
import org.jellyfin.sdk.api.operations.HlsSegmentApi
import org.jellyfin.sdk.api.operations.PlayStateApi
import org.jellyfin.sdk.api.operations.UserApi
import org.jellyfin.sdk.model.api.GeneralCommandMessage
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ChapterInfo
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.PlaybackOrder
import org.jellyfin.sdk.model.api.PlaybackProgressInfo
import org.jellyfin.sdk.model.api.PlaybackStartInfo
import org.jellyfin.sdk.model.api.PlaybackStopInfo
import org.jellyfin.sdk.model.api.RepeatMode
import org.jellyfin.sdk.model.extensions.inWholeTicks
import org.jellyfin.sdk.model.extensions.ticks
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.component.inject
import org.koin.core.qualifier.named
import timber.log.Timber
import java.util.UUID
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@Suppress("TooManyFunctions")
class PlayerViewModel(application: Application) : AndroidViewModel(application), KoinComponent, Player.Listener {
    private val apiClient: ApiClient = get()
    private val displayPreferencesApi: DisplayPreferencesApi = apiClient.displayPreferencesApi
    private val playStateApi: PlayStateApi = apiClient.playStateApi
    private val hlsSegmentApi: HlsSegmentApi = apiClient.hlsSegmentApi
    private val userApi: UserApi = apiClient.userApi

    private val appPreferences: AppPreferences by inject()
    private val lifecycleObserver = PlayerLifecycleObserver(this)
    private val audioManager: AudioManager by lazy { getApplication<Application>().getSystemService()!! }
    val notificationHelper: PlayerNotificationHelper by lazy { PlayerNotificationHelper(this) }

    // Media source handling
    // Un sélecteur par lecteur : media3 refuse d'en réutiliser un, et l'appli plantait au changement de décodeur
    private var trackSelector = DefaultTrackSelector(getApplication())
    val trackSelectionHelper = TrackSelectionHelper(this) { trackSelector }
    val queueManager = QueueManager(this)
    val mediaSourceOrNull: JellyfinMediaSource?
        get() = queueManager.getCurrentMediaSourceOrNull()
    private val mediaSegmentRepository: MediaSegmentRepository by inject()

    // ExoPlayer
    private val _player = MutableLiveData<ExoPlayer?>()
    private val _playerState = MutableLiveData<Int>()
    private val _decoderType = MutableLiveData<DecoderType>()
    val player: LiveData<ExoPlayer?> get() = _player
    val playerState: LiveData<Int> get() = _playerState
    val decoderType: LiveData<DecoderType> get() = _decoderType

    // Player Menus
    private var playerMenuHelper: PlayerMenuHelper? = null

    // Media Segments Ask to Skip
    private var askToSkipMediaSegments: List<MediaSegmentDto> = emptyList()

    private val _error = MutableLiveData<String>()
    val error: LiveData<String> = _error

    // TV build: wait for a server that fails, shown on screen and limited in time
    private val outage = PlaybackOutage()
    private var outageJob: Job? = null
    private val _waitingForServer = MutableLiveData(false)
    val waitingForServer: LiveData<Boolean> = _waitingForServer

    // TV build: « Toujours en train de regarder ? » avant de continuer une série qui défile seule
    private val stillWatching = StillWatching()
    private val _askStillWatching = MutableLiveData(false)
    val askStillWatching: LiveData<Boolean> = _askStillWatching

    // TV build: une chaîne en direct qui s'arrête : on le dit et on propose de réessayer
    private val _channelLost = MutableLiveData(false)
    val channelLost: LiveData<Boolean> = _channelLost

    // TV build: un autre épisode ou une autre chaîne se charge
    private val _switching = MutableLiveData<Boolean>()
    val switching: LiveData<Boolean> = _switching

    // TV build: une vidéo refusée deux fois par le décodeur n'est plus recopiée
    private val videoRefusals = VideoRefusals()
    private val loadErrorListener = object : AnalyticsListener {
        override fun onLoadError(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: LoadEventInfo,
            mediaLoadData: MediaLoadData,
            error: IOException,
            wasCanceled: Boolean,
        ) {
            if (isVideoLoadError(mediaLoadData.trackType, loadEventInfo.uri.path)) {
                waitForServer(outage.onLoadError(SystemClock.elapsedRealtime()))
            }
        }
    }

    private val eventLogger = EventLogger()
    private var analyticsCollector = buildAnalyticsCollector()
    private val initialTracksSelected = AtomicBoolean(false)
    private var fallbackPreferExtensionRenderers = false

    private var progressUpdateJob: Job? = null
    private var chapterMarkingUpdateJob: Job? = null
    private var skipMediaSegmentUpdateJob: Job? = null
    private var nextUpUpdateJob: Job? = null
    private var nextItemJob: Job? = null
    private var nextItem: BaseItemDto? = null
    private var mediaSegmentJob: Job? = null
    private var fallbackRetryJob: Job? = null

    /**
     * Returns the current ExoPlayer instance or null
     */
    val playerOrNull: ExoPlayer? get() = _player.value

    private val playerEventChannel: Channel<PlayerEvent> by inject(named(PLAYER_EVENT_CHANNEL))
    private val webappFunctionChannel: WebappFunctionChannel by inject()

    // TV build: null hors d'un groupe SyncPlay, rien ne change alors
    private var syncPlay: SyncPlayBridge? = null

    /** TV build: this playback follows a SyncPlay group. */
    val isInGroup: Boolean get() = syncPlay != null

    /** TV build: le lecteur vu par les commandes de l'utilisateur ; en groupe, elles passent par la page. */
    val userPlayer: Player? get() = playerOrNull?.let { player -> syncPlay?.wrap(player) ?: player }

    private val _serverMessage = MutableLiveData<ServerMessage?>()

    /** TV build: message from the server to show over the video, null once shown */
    val serverMessage: LiveData<ServerMessage?> get() = _serverMessage

    fun onServerMessageShown() {
        _serverMessage.value = null
    }

    val mediaSession: MediaSession by lazy {
        MediaSession(
            getApplication<Application>().applicationContext,
            javaClass.simpleName.removePrefix(BuildConfig.APPLICATION_ID),
        ).apply {
            @Suppress("DEPRECATION")
            setFlags(MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS or MediaSession.FLAG_HANDLES_MEDIA_BUTTONS)
            setCallback(mediaSessionCallback)
            applyDefaultLocalAudioAttributes(AudioAttributes.CONTENT_TYPE_MOVIE)
        }
    }
    private val mediaSessionCallback = PlayerMediaSessionCallback(this)

    private var displayPreferences = DisplayPreferences()
    private var autoPlayNextEpisodeEnabled: Boolean = false

    /** TV build: the account settings "remember the audio / subtitle selections", on by default in Jellyfin. */
    internal var rememberTracks = RememberTracks(audio = true, subtitles = true)
        private set

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycleObserver)

        // Load display preferences
        viewModelScope.launch {
            var customPrefs: Map<String, String?>? = null
            try {
                val displayPreferencesDto = withContext(Dispatchers.IO) {
                    displayPreferencesApi.getDisplayPreferences(
                        displayPreferencesId = Constants.DISPLAY_PREFERENCES_ID_USER_SETTINGS,
                        client = Constants.DISPLAY_PREFERENCES_CLIENT_EMBY,
                    ).content
                }

                customPrefs = displayPreferencesDto.customPrefs
            } catch (e: ApiClientException) {
                Timber.e(e, "Failed to load display preferences from API")
            }

            displayPreferences = DisplayPreferences(
                skipBackLength = customPrefs?.get(Constants.DISPLAY_PREFERENCES_SKIP_BACK_LENGTH)?.toLongOrNull()
                    ?: Constants.DEFAULT_SKIP_BACK_MS,
                skipForwardLength = customPrefs?.get(Constants.DISPLAY_PREFERENCES_SKIP_FORWARD_LENGTH)?.toLongOrNull()
                    ?: Constants.DEFAULT_SKIP_FORWARD_MS,
            )
        }

        viewModelScope.launch {
            try {
                val userConfig = withContext(Dispatchers.IO) {
                    userApi.getCurrentUser().content.configuration
                }
                autoPlayNextEpisodeEnabled = userConfig?.enableNextEpisodeAutoPlay ?: false
                userConfig?.let {
                    rememberTracks = RememberTracks(it.rememberAudioSelections, it.rememberSubtitleSelections)
                }
            } catch (e: ApiClientException) {
                Timber.e(e, "Failed to load auto play preference")
            }
        }

        // Subscribe to player events from webapp
        // Ordres restés sans lecteur pour les recevoir : ils ne concernent pas celui-ci
        do {
            val stale = playerEventChannel.tryReceive()
        } while (stale.isSuccess)
        viewModelScope.launch {
            for (event in playerEventChannel) {
                when (event) {
                    // Ordres de la page : appliqués ici, sans repasser par elle
                    PlayerEvent.Pause -> pause()
                    PlayerEvent.Resume -> play()
                    is PlayerEvent.SetPlaybackRate -> setPlaybackSpeed(event.rate)
                    PlayerEvent.Stop, PlayerEvent.Destroy -> mediaSessionCallback.onStop()
                    is PlayerEvent.Seek -> playerOrNull?.seekTo(event.duration.inWholeMilliseconds)
                    is PlayerEvent.SetVolume -> {
                        setVolume(event.volume)
                        playerOrNull?.reportPlaybackState()
                    }
                }
            }
        }
    }

    /**
     * TV build: à appeler avant de charger la vidéo. En groupe le lecteur parle à la page et n'ouvre pas sa propre
     * liaison avec le serveur, qui recevrait à sa place les ordres du groupe.
     */
    fun startSession(syncPlayId: Int?) {
        if (syncPlayId != null) {
            syncPlay = SyncPlayBridge(webappFunctionChannel, syncPlayId)
            return
        }
        // The server addresses its messages to the session of this player, so the player listens itself
        viewModelScope.launch {
            apiClient.webSocket.subscribe(GeneralCommandMessage::class)
                .catch { Timber.w(it, "Server messages unavailable") }
                .collect { ServerMessage.from(it.data)?.let { message -> _serverMessage.value = message } }
        }
    }

    private fun buildAnalyticsCollector() = DefaultAnalyticsCollector(Clock.DEFAULT).apply {
        addListener(eventLogger)
        addListener(loadErrorListener)
    }

    private fun bufferBytes(networkBuffer: String) = targetBufferBytes(networkBuffer, Runtime.getRuntime().maxMemory())

    /**
     * Setup a new [ExoPlayer] for video playback, register callbacks and set attributes
     */
    fun setupPlayer() {
        @Suppress("MagicNumber")
        val loadControl = when (appPreferences.exoPlayerNetworkBuffer) {
            Constants.NETWORK_BUFFER_LARGE -> DefaultLoadControl.Builder()
                .setBufferDurationsMs(50_000, 120_000, 2_500, 5_000)
                .setTargetBufferBytes(bufferBytes(Constants.NETWORK_BUFFER_LARGE))
                .build()
            Constants.NETWORK_BUFFER_EXTRA_LARGE -> DefaultLoadControl.Builder()
                .setBufferDurationsMs(80_000, 240_000, 5_000, 10_000)
                .setTargetBufferBytes(bufferBytes(Constants.NETWORK_BUFFER_EXTRA_LARGE))
                .build()
            else -> DefaultLoadControl()
        }
        val renderersFactory = DefaultRenderersFactory(getApplication()).apply {
            setEnableDecoderFallback(true) // Fallback only works if initialization fails, not decoding at playback time
            val rendererMode = when {
                fallbackPreferExtensionRenderers -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                else -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
            }
            setExtensionRendererMode(rendererMode)
            setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                val decoderInfoList = MediaCodecSelector.DEFAULT.getDecoderInfos(
                    mimeType,
                    requiresSecureDecoder,
                    requiresTunnelingDecoder,
                )
                // Allow decoder selection only for video track
                if (!MimeTypes.isVideo(mimeType)) {
                    return@setMediaCodecSelector decoderInfoList
                }
                val filteredDecoderList = when (decoderType.value) {
                    DecoderType.HARDWARE -> decoderInfoList.filter(MediaCodecInfo::hardwareAccelerated)
                    DecoderType.SOFTWARE -> decoderInfoList.filterNot(MediaCodecInfo::hardwareAccelerated)
                    else -> decoderInfoList
                }
                // Update the decoderType based on the first decoder selected
                filteredDecoderList.firstOrNull()?.let { decoder ->
                    val decoderType = when {
                        decoder.hardwareAccelerated -> DecoderType.HARDWARE
                        else -> DecoderType.SOFTWARE
                    }
                    _decoderType.postValue(decoderType)
                }

                filteredDecoderList
            }
        }
        trackSelector = DefaultTrackSelector(getApplication())
        _player.value = ExoPlayer.Builder(getApplication(), renderersFactory, get()).apply {
            setUsePlatformDiagnostics(false)
            setTrackSelector(trackSelector)
            setAnalyticsCollector(analyticsCollector)
            setLoadControl(loadControl)
            setWakeMode(C.WAKE_MODE_NETWORK)
            setHandleAudioBecomingNoisy(true)
        }.build().apply {
            addListener(this@PlayerViewModel)
            applyDefaultAudioAttributes(C.AUDIO_CONTENT_TYPE_MOVIE)
        }
    }

    /**
     * Release the current ExoPlayer and stop/release the current MediaSession
     */
    private fun releasePlayer() {
        endServerWait()
        syncPlay?.close(playerOrNull?.currentPosition ?: 0)
        notificationHelper.dismissNotification()
        mediaSession.isActive = false
        mediaSession.release()
        playerOrNull?.run {
            removeListener(this@PlayerViewModel)
            release()
        }
        _player.value = null
    }

    fun load(jellyfinMediaSource: JellyfinMediaSource, exoMediaSource: MediaSource, playWhenReady: Boolean) {
        val player = playerOrNull ?: return

        // Ici et non à la création : le lecteur recréé (décodeur) est repris à son chargement
        syncPlay?.attach(player)
        player.setMediaSource(exoMediaSource)
        player.prepare()

        initialTracksSelected.set(false)

        seekOnLoad(jellyfinMediaSource.item, jellyfinMediaSource.startTime)?.let { player.seekTo(it) }

        applyMediaSegments(jellyfinMediaSource)
        loadNextEpisode(jellyfinMediaSource)

        // TV build: a source that finishes loading after the app was left must not start playing
        player.playWhenReady = shouldPlayAfterLoad(playWhenReady, ProcessLifecycleOwner.get().lifecycle.currentState)

        mediaSession.setMetadata(jellyfinMediaSource.toMediaMetadata())

        if (jellyfinMediaSource is RemoteJellyfinMediaSource) {
            viewModelScope.launch {
                player.reportPlaybackStart(jellyfinMediaSource)
            }
        }
    }

    private fun startProgressUpdates() {
        if (mediaSourceOrNull != null && mediaSourceOrNull !is RemoteJellyfinMediaSource) return
        // TV build: un lecteur recréé (décodeur) ne doit pas laisser tourner l'envoi précédent
        progressUpdateJob?.cancel()
        progressUpdateJob = viewModelScope.launch {
            while (true) {
                delay(Constants.PLAYER_TIME_UPDATE_RATE)
                playerOrNull?.reportPlaybackState()
            }
        }
    }

    private fun stopProgressUpdates() {
        progressUpdateJob?.cancel()
    }

    private fun startChapterMarkingUpdates() {
        chapterMarkingUpdateJob?.cancel()
        chapterMarkingUpdateJob = viewModelScope.launch {
            while (true) {
                delay(Constants.CHAPTER_MARKING_UPDATE_DELAY)
                playerOrNull?.setWatchedChapterMarkings()
            }
        }
    }

    private fun stopChapterMarkingUpdates() {
        chapterMarkingUpdateJob?.cancel()
    }

    private fun startSkipMediaSegmentUpdates() {
        skipMediaSegmentUpdateJob?.cancel()
        skipMediaSegmentUpdateJob = viewModelScope.launch {
            while (true) {
                delay(Constants.SKIP_MEDIA_SEGMENT_UPDATE_DELAY)
                playerOrNull?.updateSkipMediaSegmentButton()
            }
        }
    }

    private fun stopSkipMediaSegmentUpdates() {
        skipMediaSegmentUpdateJob?.cancel()
    }

    private fun startNextUpUpdates() {
        nextUpUpdateJob?.cancel()
        nextUpUpdateJob = viewModelScope.launch {
            while (true) {
                delay(Constants.SKIP_MEDIA_SEGMENT_UPDATE_DELAY)
                playerOrNull?.updateNextUpCard()
            }
        }
    }

    private fun stopNextUpUpdates() {
        nextUpUpdateJob?.cancel()
    }

    // TV build: details of the following episode, only if the account chains the episodes
    private fun loadNextEpisode(jellyfinMediaSource: JellyfinMediaSource) {
        nextItemJob?.cancel()
        nextItem = null
        playerMenuHelper?.nextUpCard?.onItemChanged(jellyfinMediaSource.itemId)
        if (jellyfinMediaSource.item?.type != BaseItemKind.EPISODE) return

        nextItemJob = viewModelScope.launch {
            nextItem = queueManager.getNextItem()?.takeIf { it.type == BaseItemKind.EPISODE }
        }
    }

    private val _queueCompleted = MutableLiveData<Unit>()

    /** TV build: the list of channels, programs or episodes of the video being played has arrived. */
    val queueCompleted: LiveData<Unit> get() = _queueCompleted

    // TV build: the list comes once the video is loading, what was built without it is redone
    fun onQueueCompleted() {
        _queueCompleted.value = Unit
        mediaSourceOrNull?.let(::loadNextEpisode)
        val player = playerOrNull ?: return
        updateSessionState(player)
        notificationHelper.postNotification()
    }

    private fun updateSessionState(player: Player) {
        var playbackActions = SUPPORTED_VIDEO_PLAYER_PLAYBACK_ACTIONS
        if (queueManager.hasPrevious()) {
            playbackActions = playbackActions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        }
        if (queueManager.hasNext()) {
            playbackActions = playbackActions or PlaybackState.ACTION_SKIP_TO_NEXT
        }
        mediaSession.setPlaybackState(player, playbackActions)
    }

    private fun Player.updateNextUpCard() {
        val episode = nextItem.takeIf { autoPlayNextEpisodeEnabled }
        playerMenuHelper?.nextUpCard?.update(episode, currentPosition, duration, playbackParameters.speed)
    }

    /**
     * Updates the decoder of the [Player]. This will destroy the current player and
     * recreate the player with the selected decoder type
     */
    fun updateDecoderType(type: DecoderType) {
        _decoderType.postValue(type)
        analyticsCollector.release()
        val playedTime = (playerOrNull?.currentPosition ?: 0L).milliseconds
        val oldPlayer = playerOrNull
        val recreate = {
            // Stop and release the player without ending playback
            oldPlayer?.run {
                removeListener(this@PlayerViewModel)
                release()
            }
            analyticsCollector = buildAnalyticsCollector()
            setupPlayer()
            playerOrNull
        }
        recreatePlayer(oldPlayer, recreate) { playWhenReady ->
            queueManager.getCurrentMediaSourceOrNull()?.startTime = playedTime
            queueManager.tryRestartPlayback(playWhenReady)
        }
    }

    private suspend fun Player.reportPlaybackStart(mediaSource: RemoteJellyfinMediaSource) {
        try {
            val isPaused = !isPlaying
            withContext(Dispatchers.IO) {
                playStateApi.reportPlaybackStart(
                    PlaybackStartInfo(
                        itemId = mediaSource.itemId,
                        playMethod = mediaSource.playMethod,
                        playSessionId = mediaSource.playSessionId,
                        liveStreamId = mediaSource.liveStreamId,
                        audioStreamIndex = mediaSource.selectedAudioStream?.index,
                        subtitleStreamIndex = mediaSource.selectedSubtitleStream?.index,
                        isPaused = isPaused,
                        isMuted = false,
                        canSeek = true,
                        positionTicks = mediaSource.startTime.inWholeTicks,
                        volumeLevel = audioManager.getVolumeLevelPercent(),
                        repeatMode = RepeatMode.REPEAT_NONE,
                        playbackOrder = PlaybackOrder.DEFAULT,
                    ),
                )
            }
        } catch (e: ApiClientException) {
            Timber.e(e, "Failed to report playback start")
        }
    }

    private fun Player.setWatchedChapterMarkings() {
        val playbackPosition = currentPosition.milliseconds
        val chapters = mediaSourceOrNull?.item?.chapters ?: return
        val startPositions = chapters.map { c -> c.startPositionTicks.ticks }
        val chapterMarkings = playerMenuHelper?.chapterMarkings?.markings ?: emptyList()

        startPositions.zip(chapterMarkings).forEach { (pos, marking) ->
            val color = if (playbackPosition >= pos) R.color.player_chapter_mark_played else R.color.player_chapter_mark
            marking.setColor(color)
        }
    }

    private fun Player.updateSkipMediaSegmentButton() {
        val mediaSegments = askToSkipMediaSegments
        val playbackPosition = currentPosition.milliseconds
        val currentMediaSegment = mediaSegments.find { seg -> playbackPosition in seg.start..seg.end }
        if (currentMediaSegment != null) {
            playerMenuHelper?.skipMediaSegmentButton?.showSkipSegmentButton(currentMediaSegment)
        } else {
            playerMenuHelper?.skipMediaSegmentButton?.hideSkipSegmentButton()
        }
    }

    private suspend fun Player.reportPlaybackState() {
        val mediaSource = mediaSourceOrNull as? RemoteJellyfinMediaSource ?: return
        val playbackPosition = currentPosition.milliseconds
        if (playbackState != Player.STATE_ENDED) {
            val stream = AudioManager.STREAM_MUSIC
            val volumeRange = audioManager.getVolumeRange(stream)
            val currentVolume = audioManager.getStreamVolume(stream)
            val isPaused = !isPlaying
            try {
                withContext(Dispatchers.IO) {
                    playStateApi.reportPlaybackProgress(
                        PlaybackProgressInfo(
                            itemId = mediaSource.itemId,
                            playMethod = mediaSource.playMethod,
                            playSessionId = mediaSource.playSessionId,
                            liveStreamId = mediaSource.liveStreamId,
                            audioStreamIndex = mediaSource.selectedAudioStream?.index,
                            subtitleStreamIndex = mediaSource.selectedSubtitleStream?.index,
                            isPaused = isPaused,
                            isMuted = false,
                            canSeek = true,
                            positionTicks = playbackPosition.inWholeTicks,
                            volumeLevel = (currentVolume - volumeRange.first) * Constants.PERCENT_MAX / volumeRange.width,
                            repeatMode = RepeatMode.REPEAT_NONE,
                            playbackOrder = PlaybackOrder.DEFAULT,
                        ),
                    )
                }
            } catch (e: ApiClientException) {
                Timber.e(e, "Failed to report playback progress")
            }
        }
    }

    /** TV build: tell the server where an element left with the previous or next button was stopped. */
    private suspend fun reportElementLeft(left: JellyfinMediaSource?, positionMs: Long) {
        val mediaSource = left as? RemoteJellyfinMediaSource ?: return
        if (mediaSource === mediaSourceOrNull) return
        try {
            withContext(Dispatchers.IO) {
                playStateApi.reportPlaybackStopped(
                    PlaybackStopInfo(
                        itemId = mediaSource.itemId,
                        positionTicks = positionMs.milliseconds.inWholeTicks,
                        playSessionId = mediaSource.playSessionId,
                        liveStreamId = mediaSource.liveStreamId,
                        failed = false,
                    ),
                )
            }
        } catch (e: ApiClientException) {
            Timber.e(e, "Failed to report playback stop")
        }
    }

    private fun reportPlaybackStop() {
        val mediaSource = mediaSourceOrNull as? RemoteJellyfinMediaSource ?: return
        val player = playerOrNull ?: return
        val hasFinished = hasFinished(player.playbackState, mediaSource.item)
        val lastPositionTicks = when {
            hasFinished -> mediaSource.runTime.inWholeTicks
            else -> player.currentPosition.milliseconds.inWholeTicks
        }

        // viewModelScope may already be cancelled at this point, so we need to fallback
        CoroutineScope(Dispatchers.Main).launch {
            try {
                // Report stopped playback
                withContext(Dispatchers.IO) {
                    playStateApi.reportPlaybackStopped(
                        PlaybackStopInfo(
                            itemId = mediaSource.itemId,
                            positionTicks = lastPositionTicks,
                            playSessionId = mediaSource.playSessionId,
                            liveStreamId = mediaSource.liveStreamId,
                            failed = false,
                        ),
                    )
                }

                // Mark video as watched if playback finished
                if (hasFinished) {
                    withContext(Dispatchers.IO) {
                        playStateApi.markPlayedItem(itemId = mediaSource.itemId)
                    }
                }

                // Stop active encoding if transcoding
                stopTranscoding(mediaSource)
            } catch (e: ApiClientException) {
                Timber.e(e, "Failed to report playback stop")
            }
        }
    }

    suspend fun stopTranscoding(mediaSource: RemoteJellyfinMediaSource) {
        if (mediaSource.playMethod == PlayMethod.TRANSCODE) {
            withContext(Dispatchers.IO) {
                hlsSegmentApi.stopEncodingProcess(
                    deviceId = apiClient.deviceInfo.id,
                    playSessionId = mediaSource.playSessionId,
                )
            }
        }
    }

    private fun applyMediaSegments(jellyfinMediaSource: JellyfinMediaSource) {
        // TV build: nothing of the previous element may stay, neither its button nor a late answer
        mediaSegmentJob?.cancel()
        askToSkipMediaSegments = emptyList()
        playerMenuHelper?.skipMediaSegmentButton?.hideSkipSegmentButton()

        mediaSegmentJob = viewModelScope.launch {
            if (jellyfinMediaSource.item != null) {
                val mediaSegments = mediaSegmentRepository.getSegmentsForItem(jellyfinMediaSource.item)
                val newAskToSkipMediaSegments = mutableListOf<MediaSegmentDto>()

                for (mediaSegment in mediaSegments) {
                    val action = mediaSegmentRepository.getMediaSegmentAction(mediaSegment)

                    when (action) {
                        MediaSegmentAction.SKIP -> addSkipAction(mediaSegment)
                        MediaSegmentAction.ASK_TO_SKIP -> newAskToSkipMediaSegments.add(mediaSegment)
                        MediaSegmentAction.NOTHING -> Unit
                    }
                }

                askToSkipMediaSegments = newAskToSkipMediaSegments
                // TV build: the answer may arrive once the playback has already started
                if (newAskToSkipMediaSegments.isNotEmpty() && playerOrNull?.isPlaying == true) {
                    startSkipMediaSegmentUpdates()
                }
            }
        }
    }

    private fun addSkipAction(mediaSegment: MediaSegmentDto) {
        // TV build: en groupe, un saut automatique local décalerait cet appareil des autres
        if (syncPlay != null) return
        val player = playerOrNull ?: return

        player
            .createMessage { _, _ ->
                viewModelScope.launch(Dispatchers.Main) {
                    player.seekTo(mediaSegment.end.inWholeMilliseconds)
                }
            }
            // Segments at position 0 will never be hit by ExoPlayer so we need to add a minimum value
            .setPosition(mediaSegment.start.inWholeMilliseconds.coerceAtLeast(1))
            .setDeleteAfterDelivery(false)
            .send()
    }

    // Player controls
    fun play() {
        playerOrNull?.play()
    }

    fun pause() {
        playerOrNull?.pause()
    }

    fun userPlay() {
        userPlayer?.play()
    }

    fun userPause() {
        userPlayer?.pause()
    }

    fun userSeekTo(positionMs: Long) {
        userPlayer?.seekTo(positionMs)
    }

    val skipBackMs: Long get() = displayPreferences.skipBackLength
    val skipForwardMs: Long get() = displayPreferences.skipForwardLength

    /** TV build: the programme now shown by a live channel, null when the server cannot tell. */
    suspend fun loadCurrentProgram(channelId: UUID): BaseItemDto? = try {
        withContext(Dispatchers.IO) { apiClient.userLibraryApi.getItem(channelId).content.currentProgram }
    } catch (e: ApiClientException) {
        Timber.w(e, "Failed to load the current programme of channel $channelId")
        null
    }

    /** TV build: the number on the NotifySync bell, null without the plugin or on error. */
    internal suspend fun loadNotifications(): List<Notification>? = apiClient.notifications()

    suspend fun loadUnseenNotifications(): Int? = loadNotifications()?.let(::unseenCount)

    internal suspend fun sendNotificationAction(action: NotificationAction): Boolean = apiClient.send(action)

    val serverUrl: String get() = apiClient.baseUrl.orEmpty()

    /** TV build: la page, derrière le lecteur, va sur la fiche du titre sans le lire. */
    fun openDetails(itemId: String) {
        detailsScript(itemId)?.let(webappFunctionChannel::call)
    }

    fun rewind() {
        userPlayer?.seekToOffset(displayPreferences.skipBackLength.unaryMinus())
    }

    fun fastForward() {
        userPlayer?.seekToOffset(displayPreferences.skipForwardLength)
    }

    private fun getCurrentChapterStartPosition(chapters: List<ChapterInfo>, playbackPosition: Duration): Duration? {
        val startPositions = chapters.map { c -> c.startPositionTicks.ticks }
        return startPositions.findLast { pos -> playbackPosition >= pos }
    }

    private fun getNextChapterStartPosition(chapters: List<ChapterInfo>, playbackPosition: Duration): Duration? {
        val startPositions = chapters.map { c -> c.startPositionTicks.ticks }
        val currentChapterIdx = startPositions.indexOfLast { pos -> playbackPosition >= pos }
        if (currentChapterIdx == -1) return null
        val nextChapterIndex = currentChapterIdx + 1
        return startPositions.getOrElse(nextChapterIndex) { _ -> Duration.INFINITE }
    }

    fun previousChapter() {
        val chapters = mediaSourceOrNull?.item?.chapters ?: return
        val currentPosition = playerOrNull?.currentPosition?.milliseconds ?: return

        // Update the playback position to be slightly in the past, to check if we should go back to the beginning of the current
        // chapter or the previous one, if not enough time has elapsed since the start of the current chapter
        val skipToPreviousDuration = Constants.MAX_SKIP_TO_PREV_CHAPTER_MS.milliseconds
        val playbackPosition = currentPosition - skipToPreviousDuration
        // If we'd end up with a negative position then we need to play the previous item
        if (playbackPosition < Duration.ZERO) {
            skipToPrevious()
        } else {
            val seekToPosition = getCurrentChapterStartPosition(chapters, playbackPosition) ?: return
            userSeekTo(seekToPosition.inWholeMilliseconds)
        }
    }

    fun nextChapter() {
        val chapters = mediaSourceOrNull?.item?.chapters ?: return
        val currentPosition = playerOrNull?.currentPosition?.milliseconds ?: return
        val playbackPosition = getNextChapterStartPosition(chapters, currentPosition) ?: return

        if (playbackPosition == Duration.INFINITE) {
            skipToNext()
        } else {
            userSeekTo(playbackPosition.inWholeMilliseconds)
        }
    }

    fun showError(error: PlayerException) {
        _error.postValue(getApplication<Application>().getString(error.messageRes))
    }

    fun skipToPrevious() {
        val player = playerOrNull ?: return
        // TV build: « précédent » change tout de suite de chaîne ou de programme
        val zaps = queueManager.zapKind != null && queueManager.hasPrevious()
        val group = syncPlay
        when {
            group != null && (zaps || player.currentPosition <= Constants.MAX_SKIP_TO_PREV_MS) -> group.previous()
            // Skip to previous element
            zaps || player.currentPosition <= Constants.MAX_SKIP_TO_PREV_MS -> viewModelScope.launch {
                pause()
                val left = mediaSourceOrNull
                val position = player.currentPosition
                if (queueManager.previous()) {
                    reportElementLeft(left, position)
                } else {
                    // TV build: back to the start only if it was almost there, a failed zap goes on where it was
                    if (position <= Constants.MAX_SKIP_TO_PREV_MS) playerOrNull?.seekTo(0)
                    play()
                }
            }
            // Rewind to start of track if not at the start already
            else -> userSeekTo(0)
        }
    }

    /** TV build: play an episode chosen in the list, the position of the one being left is saved first. */
    fun playEpisode(episode: BaseItemDto, season: List<BaseItemDto>) {
        syncPlay?.let { group ->
            group.playEpisodes(season.map { it.id }.dropWhile { it != episode.id })
            return
        }
        viewModelScope.launch {
            val left = mediaSourceOrNull
            val state = getStateAndPause() ?: return@launch
            // Le serveur n'est prévenu que si le choix a marché : sinon la vidéo quittée continue
            if (queueManager.playEpisode(episode, season)) {
                reportElementLeft(left, state.position.inWholeMilliseconds)
            } else if (state.playWhenReady) {
                play()
            }
        }
    }

    private suspend fun playNextOrAsk() {
        // TV build: only episodes follow each other by themselves
        val goesOn = autoPlayNextEpisodeEnabled && queueManager.zapKind == null && queueManager.hasNext()
        when {
            // TV build: « suivant » demandé tout à la fin : la vidéo quittée se termine pendant le chargement
            queueManager.switchingItem -> Unit
            // En groupe, la page demande la suite ou ferme le lecteur
            syncPlay != null && !isLiveChannel(queueManager.getCurrentMediaSourceOrNull()?.item) -> Unit
            // Une chaîne ne se finit pas : son flux s'est arrêté, le lecteur reste et le dit
            isLiveChannel(queueManager.getCurrentMediaSourceOrNull()?.item) -> onChannelLost()
            _askStillWatching.value == true -> Unit
            goesOn && stillWatching.onEpisodeEnded() -> _askStillWatching.value = true
            !goesOn || !queueManager.next() -> releasePlayer()
        }
    }

    fun onRemoteKey() = stillWatching.onRemoteKey()

    fun continueWatching() {
        _askStillWatching.value = false
        stillWatching.onRemoteKey()
        viewModelScope.launch {
            if (!queueManager.next()) releasePlayer()
        }
    }

    fun stopWatching() {
        _askStillWatching.value = false
        _channelLost.value = false
        releasePlayer()
    }

    fun onChannelLost() {
        _channelLost.value = true
    }

    /** TV build: redemande la chaîne arrêtée, la question revient si elle ne répond toujours pas. */
    fun retryChannel() {
        _channelLost.value = false
        viewModelScope.launch { queueManager.reloadChannel() }
    }

    /** TV build: indicateur à l'écran pendant qu'un autre élément se charge. */
    fun onSwitching(active: Boolean) {
        _switching.value = active
        if (!active && outageJob == null) _waitingForServer.value = false
    }

    /** TV build: le serveur n'a pas répondu, un nouvel essai va partir. */
    fun onSwitchRetry() {
        _waitingForServer.value = true
    }

    fun skipToNext() {
        syncPlay?.let { group ->
            group.next()
            return
        }
        viewModelScope.launch {
            val left = mediaSourceOrNull
            val position = playerOrNull?.currentPosition ?: return@launch
            if (queueManager.next()) reportElementLeft(left, position)
        }
    }

    fun skipMediaSegment(mediaSegmentDto: MediaSegmentDto?) {
        val mediaSegment = mediaSegmentDto ?: return
        userSeekTo(mediaSegment.end.inWholeMilliseconds + 1)
    }

    fun getStateAndPause(): PlayState? {
        val player = playerOrNull ?: return null

        val playWhenReady = player.playWhenReady
        player.pause()
        val position = player.contentPosition.milliseconds

        return PlayState(playWhenReady, position)
    }

    fun logTracks() {
        playerOrNull?.logTracks(analyticsCollector)
    }

    suspend fun changeBitrate(bitrate: Int?): Boolean {
        val changed = queueManager.changeBitrate(bitrate)
        // TV build: remembered for the next videos, « Auto » goes back to the web settings
        if (changed) appPreferences.playerBitrate = bitrate
        return changed
    }

    /**
     * Set the playback speed to [speed]
     *
     * @return true if the speed was changed
     */
    fun setPlaybackSpeed(speed: Float): Boolean {
        val player = playerOrNull ?: return false

        val parameters = player.playbackParameters
        if (parameters.speed != speed) {
            player.playbackParameters = parameters.withSpeed(speed)
            return true
        }
        return false
    }

    fun stop() {
        pause()
        reportPlaybackStop()
        releasePlayer()
    }

    private fun setVolume(percent: Int) {
        if (audioManager.isVolumeFixed) return
        val stream = AudioManager.STREAM_MUSIC
        val volumeRange = audioManager.getVolumeRange(stream)
        val scaled = volumeRange.scaleInRange(percent)
        audioManager.setStreamVolume(stream, scaled, 0)
    }

    @Deprecated("Deprecated in Java")
    @SuppressLint("SwitchIntDef")
    override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
        val player = playerOrNull ?: return

        // Notify fragment of current state
        _playerState.value = playbackState
        followServerWait(playbackState)

        // Initialise various components
        if (playbackState == Player.STATE_READY) {
            if (!initialTracksSelected.getAndSet(true)) {
                trackSelectionHelper.selectInitialTracks()
            }
            mediaSession.isActive = true
            notificationHelper.postNotification()
        }

        // Setup or stop regular progress updates
        if (playbackState == Player.STATE_READY && playWhenReady) {
            startProgressUpdates()
            if (!playerMenuHelper?.chapterMarkings?.markings.isNullOrEmpty()) {
                startChapterMarkingUpdates()
            }
            if (askToSkipMediaSegments.isNotEmpty()) {
                startSkipMediaSegmentUpdates()
            }
            startNextUpUpdates()
        } else {
            stopProgressUpdates()
            stopChapterMarkingUpdates()
            stopSkipMediaSegmentUpdates()
            stopNextUpUpdates()
        }

        // Update media session
        updateSessionState(player)

        // Force update playback state and position
        viewModelScope.launch {
            when (playbackState) {
                Player.STATE_READY, Player.STATE_BUFFERING -> {
                    player.reportPlaybackState()
                }
                Player.STATE_ENDED -> {
                    reportPlaybackStop()
                    playNextOrAsk()
                }
            }
        }
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        super.onPositionDiscontinuity(oldPosition, newPosition, reason)
        playerOrNull?.setWatchedChapterMarkings()
        playerOrNull?.updateSkipMediaSegmentButton()
        playerOrNull?.updateNextUpCard()
    }

    override fun onPlayerError(error: PlaybackException) {
        if (isVideoDecoderFailure(error.cause)) rememberRefusedVideo()
        // TV build: les décodeurs de secours (FFmpeg) ne savent que l'audio : une vidéo refusée passe par le transcodage
        if (error.cause is MediaCodecDecoderException && !isVideoDecoderFailure(error.cause) && !fallbackPreferExtensionRenderers) {
            Timber.e(error.cause, "Decoder failed, attempting to restart playback with decoder extensions preferred")
            // TV build: restart where the playback stopped, not at the position it was first opened at
            val playedTime = (playerOrNull?.currentPosition ?: 0L).milliseconds
            val oldPlayer = playerOrNull
            val recreate = {
                oldPlayer?.run {
                    removeListener(this@PlayerViewModel)
                    release()
                }
                fallbackPreferExtensionRenderers = true
                // TV build: the collector of a released player stops notifying its listeners
                analyticsCollector = buildAnalyticsCollector()
                setupPlayer()
                playerOrNull
            }
            // TV build: la vitesse et la pause passent au nouveau lecteur
            recreatePlayer(oldPlayer, recreate) { playWhenReady ->
                queueManager.getCurrentMediaSourceOrNull()?.startTime = playedTime
                queueManager.tryRestartPlayback(playWhenReady)
            }
        } else {
            Timber.w(error, "Playback error, attempting fallback")
            if (isServerError(error.errorCode)) {
                val now = SystemClock.elapsedRealtime()
                outage.onStalled(now)
                waitForServer(outage.onLoadError(now))
            }
            val startPosition = (playerOrNull?.currentPosition ?: 0L).milliseconds
            fallbackRetryJob?.cancel()
            fallbackRetryJob = viewModelScope.launch {
                // TV build: stop() reports the position reached, so that the playback can be resumed
                retryOrLeave(
                    errorCode = error.errorCode,
                    retry = { queueManager.restartPlaybackWithFallback(startPosition, isVideoDecoderFailure(error.cause)) },
                    showMessage = ::showMessage,
                    leave = ::stop,
                )
            }
        }
    }

    /** TV build: retient le niveau que le décodeur de cet appareil vient de refuser, pour les prochaines lectures. */
    private fun rememberRefusedVideo() {
        val source = queueManager.getCurrentMediaSourceOrNull() ?: return
        val stream = source.selectedVideoStream ?: return
        val codec = stream.codec ?: return
        val level = stream.level?.toInt()?.takeIf { it > 0 } ?: return
        appPreferences.refusedVideoLevels =
            videoRefusals.record(appPreferences.refusedVideoLevels, source.itemId, codec, level)
        Timber.i("The decoder of this device refused %s level %d", codec, level)
    }

    private fun showMessage(@StringRes message: Int) {
        _error.postValue(getApplication<Application>().getString(message))
    }

    private fun followServerWait(playbackState: Int) {
        when (playbackState) {
            Player.STATE_BUFFERING, Player.STATE_IDLE -> waitForServer(outage.onStalled(SystemClock.elapsedRealtime()))
            else -> endServerWait()
        }
    }

    private fun waitForServer(deadline: Long?) {
        if (deadline == null || outageJob != null) return
        _waitingForServer.value = true
        outageJob = viewModelScope.launch {
            delay(deadline - SystemClock.elapsedRealtime())
            Timber.w("The server did not recover in time, leaving the player")
            fallbackRetryJob?.cancel()
            showMessage(R.string.player_error_playback_interrupted)
            stop()
        }
    }

    private fun endServerWait() {
        outage.onResumed()
        outageJob?.cancel()
        outageJob = null
        _waitingForServer.value = false
    }

    fun cancelFallbackRetry() {
        endServerWait()
        fallbackRetryJob?.cancel()
        fallbackRetryJob = null
    }

    override fun onCleared() {
        reportPlaybackStop()
        ProcessLifecycleOwner.get().lifecycle.removeObserver(lifecycleObserver)
        releasePlayer()
    }

    fun setPlayerMenuHelper(menuHelper: PlayerMenuHelper) {
        playerMenuHelper = menuHelper
    }
}

private const val MEBIBYTE = 1024 * 1024
private const val LARGE_BUFFER_BYTES = 192L * MEBIBYTE
private const val EXTRA_LARGE_BUFFER_BYTES = 256L * MEBIBYTE

/**
 * Mémoire accordée aux tampons « Large » et « Très large » : sans elle Media3 s'arrête à sa valeur habituelle (environ
 * 138 Mo pour une vidéo) bien avant la durée demandée. Jamais plus de la moitié de la mémoire de l'appli ; si cette
 * moitié n'apporte rien de plus, [C.LENGTH_UNSET] laisse faire Media3.
 */
internal fun targetBufferBytes(networkBuffer: String, maxMemory: Long): Int {
    val wanted = when (networkBuffer) {
        Constants.NETWORK_BUFFER_LARGE -> LARGE_BUFFER_BYTES
        Constants.NETWORK_BUFFER_EXTRA_LARGE -> EXTRA_LARGE_BUFFER_BYTES
        else -> return C.LENGTH_UNSET
    }
    val target = minOf(wanted, maxMemory / 2).toInt()
    val media3Default = DefaultLoadControl.DEFAULT_VIDEO_BUFFER_SIZE + DefaultLoadControl.DEFAULT_AUDIO_BUFFER_SIZE
    return if (target > media3Default) target else C.LENGTH_UNSET
}
