package org.jellyfin.mobile.player.ui

import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.widget.AppCompatImageView
import androidx.appcompat.widget.AppCompatTextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.get
import androidx.core.view.isVisible
import androidx.core.view.size
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.TimeBar
import org.jellyfin.mobile.R
import org.jellyfin.mobile.databinding.ExoPlayerControlViewBinding
import org.jellyfin.mobile.databinding.FragmentPlayerBinding
import org.jellyfin.mobile.player.queue.ZapKind
import org.jellyfin.mobile.player.queue.hasEpisodeList
import org.jellyfin.mobile.player.qualityoptions.QualityOptionsProvider
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.mobile.player.ui.playermenuhelper.NextUpCard
import org.jellyfin.mobile.player.ui.playermenuhelper.NextUpViews
import org.jellyfin.mobile.player.ui.playermenuhelper.PlayerMenuHelper
import org.jellyfin.mobile.player.ui.playermenuhelper.SkipMediaSegmentButton
import org.jellyfin.sdk.model.api.ChapterInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.PlayMethod
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.text.DecimalFormat
import java.util.Locale

/**
 *  Provides a menu UI for audio, subtitle and video stream selection
 */
class PlayerMenus(
    private val fragment: PlayerFragment,
    private val playerBinding: FragmentPlayerBinding,
    private val playerControlsBinding: ExoPlayerControlViewBinding,
) : KoinComponent {

    private val context = playerBinding.root.context
    private val qualityOptionsProvider: QualityOptionsProvider by inject()
    private val previousButton: View by playerControlsBinding::previousButton
    private val nextButton: View by playerControlsBinding::nextButton
    private val previousChapterButton: View by playerControlsBinding::previousChapterButton
    private val nextChapterButton: View by playerControlsBinding::nextChapterButton
    private val audioStreamsButton: View by playerControlsBinding::audioStreamsButton
    private val episodesButton: View by playerControlsBinding::episodesButton
    private val subtitlesButton: ImageButton by playerControlsBinding::subtitlesButton
    private val settingsButton: View by playerControlsBinding::settingsButton
    private val subtitleTrackText: TextView by playerControlsBinding::subtitleTrackText
    private val playbackInfo: TextView by playerBinding::playbackInfo
    private val audioStreamsMenu: PopupMenu = createAudioStreamsMenu()
    private val subtitlesMenu: PopupMenu = createSubtitlesMenu()
    private val speedMenu: PopupMenu = createSpeedMenu()
    private val qualityMenu: PopupMenu = createQualityMenu()
    private var watchedSize: String? = null
    private val decoderMenu: PopupMenu = createDecoderMenu()
    private val settingsMenu: PopupMenu = createSettingsMenu()
    private val bubble = PlayerBubbleMenu()
    val isMenuShowing: Boolean get() = bubble.isShowing

    /** TV build: le menu ouvert est la liste des épisodes, chaînes ou programmes. */
    var isEpisodeListShowing = false
        private set
    private val chapterMarkingContainer: ConstraintLayout by playerControlsBinding::chapterMarkingContainer
    private val exoProgress: DefaultTimeBar by playerControlsBinding::exoProgress
    private val seekBarContainer: View by playerControlsBinding::seekBarContainer
    private val trickplayContainer: View by playerControlsBinding::trickplayContainer
    private val trickplayThumbnail: AppCompatImageView by playerControlsBinding::trickplayThumbnail
    private val trickplayTime: AppCompatTextView by playerControlsBinding::trickplayTime
    private val skipSegmentButton: Button by playerBinding::skipSegmentButton

    private var subtitleCount = 0
    private var subtitlesEnabled = false
    private var subtitleTitle: CharSequence? = null

    private val trickplayHelper = TrickplayHelper(
        trickplayContainer,
        trickplayThumbnail,
        seekBarContainer,
        trickplayTime,
    )

    private val playerMenuHelper: PlayerMenuHelper = PlayerMenuHelper(
        skipMediaSegmentButton = SkipMediaSegmentButton(
            skipSegmentButton,
            playerBinding.playerView,
            fragment::updateOverlayPlacement,
            callback = fragment::onSkipMediaSegment,
        ),
        nextUpCard = NextUpCard(
            NextUpViews(playerBinding),
            playerBinding.playerView,
            fragment::onSkipToNext,
            fragment::updateOverlayPlacement,
        ),
    )

    init {
        exoProgress.addListener(object : TimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: TimeBar, position: Long) = trickplayHelper.onScrubMove(position)
            override fun onScrubMove(timeBar: TimeBar, position: Long) = trickplayHelper.onScrubMove(position)
            override fun onScrubStop(
                timeBar: TimeBar,
                position: Long,
                cancelled: Boolean,
            ) = trickplayHelper.onScrubStop()
        })

        previousButton.setOnClickListener {
            fragment.onSkipToPrevious()
        }
        nextButton.setOnClickListener {
            fragment.onSkipToNext()
        }
        previousChapterButton.setOnClickListener {
            fragment.onPreviousChapter()
        }
        nextChapterButton.setOnClickListener {
            fragment.onNextChapter()
        }
        episodesButton.setOnClickListener {
            fragment.onShowEpisodes()
        }
        audioStreamsButton.setOnClickListener {
            open(audioStreamsMenu, audioStreamsButton, R.string.player_menu_audio, wide = true)
        }
        subtitlesButton.setOnClickListener {
            when (subtitleCount) {
                0 -> return@setOnClickListener
                1 -> {
                    fragment.toggleSubtitles { enabled ->
                        subtitlesEnabled = enabled
                        // The only track is listed after the "none" item
                        subtitleTitle = subtitlesMenu.menu[subtitlesMenu.menu.size - 1].title
                        updateSubtitlesButton()
                    }
                }
                else -> open(subtitlesMenu, subtitlesButton, R.string.player_menu_subtitles, wide = true)
            }
        }
        settingsButton.setOnClickListener {
            open(settingsMenu, settingsButton, R.string.player_menu_settings, ::currentSetting)
        }
        playbackInfo.setOnClickListener {
            dismissPlaybackInfo()
        }

        fragment.setPlayerMenuHelper(playerMenuHelper)
    }

    fun onQueueChanged(mediaSource: JellyfinMediaSource, hasPrevious: Boolean, hasNext: Boolean, zap: ZapKind?) {
        // previousButton rewinds at the start of a list of episodes; there is nothing before the first channel
        previousButton.showSkipAvailability(zap == null || hasPrevious)
        nextButton.showSkipAvailability(hasNext)

        episodesButton.isVisible = zap != null || mediaSource.item?.hasEpisodeList() == true
    }

    fun onQueueItemChanged(mediaSource: JellyfinMediaSource, hasPrevious: Boolean, hasNext: Boolean, zap: ZapKind?) {
        onQueueChanged(mediaSource, hasPrevious, hasNext, zap)

        trickplayHelper.onMediaSourceChanged(mediaSource)

        val chapters = mediaSource.item?.chapters
        updateChapterButtons(!chapters.isNullOrEmpty())
        val runTimeTicks = mediaSource.item?.runTimeTicks
        setChapterMarkings(chapters, runTimeTicks)

        val videoStream = mediaSource.selectedVideoStream

        val audioStreams = mediaSource.audioStreams
        buildMenuItems(
            audioStreamsMenu.menu,
            AUDIO_MENU_GROUP,
            audioStreams,
            mediaSource.selectedAudioStream,
        )
        // TV build: the audio tracks are named in the language of the TV, like the subtitle tracks
        val words = AudioWords(
            default = context.getString(R.string.player_audio_default),
            stereo = context.getString(R.string.player_audio_stereo),
            unknown = context.getString(R.string.player_subtitle_unknown_language),
        )
        val locale = context.resources.configuration.locales[0]
        val audioNames = audioLabels(audioStreams, words, locale)
        // Les informations de lecture gardent le format de chaque piste
        val technicalNames = audioLabels(audioStreams, words, locale, withCodec = true)
        audioNames.forEach { (index, name) -> audioStreamsMenu.menu.findItem(index)?.title = name }

        val subtitleStreams = mediaSource.subtitleStreams
        val selectedSubtitleStream = mediaSource.selectedSubtitleStream
        showSubtitleTracks(subtitleStreams, selectedSubtitleStream)

        when (mediaSource) {
            is RemoteJellyfinMediaSource -> buildQualityMenu(
                qualityMenu.menu,
                mediaSource.maxStreamingBitrate,
                videoStream?.width,
                videoStream?.height,
                // Un flux converti n'a plus la taille d'origine, qu'on ne connaît alors pas
                transcoding = mediaSource.playMethod == PlayMethod.TRANSCODE,
            )
        }

        val methodName = when (mediaSource.playMethod) {
            PlayMethod.DIRECT_PLAY -> R.string.player_method_direct_play
            PlayMethod.DIRECT_STREAM -> R.string.player_method_direct_stream
            PlayMethod.TRANSCODE -> R.string.player_method_transcode
        }
        val playMethod = context.getString(R.string.playback_info_play_method, context.getString(methodName))
        val videoTracksInfo = buildMediaStreamsInfo(
            mediaStreams = listOfNotNull(videoStream),
            prefix = R.string.playback_info_video_streams,
            maxStreams = MAX_VIDEO_STREAMS_DISPLAY,
            // Le titre de la piste (« E13 ») ne dit rien de l'image, mais il peut porter la taille : on la remet
            streamName = { stream ->
                val name = stream.displayTitle?.removePrefix("${stream.title} - ")
                val size = qualityOptionsProvider.sizeName(stream.width, stream.height)
                if (name == null || size == null || size in name) name else "$size - $name"
            },
            streamSuffix = { stream ->
                stream.bitRate?.let { bitrate -> " (${formatBitrate(bitrate.toDouble())})" }.orEmpty()
            },
        )
        val audioTracksInfo = buildMediaStreamsInfo(
            mediaStreams = audioStreams,
            prefix = R.string.playback_info_audio_streams,
            maxStreams = MAX_AUDIO_STREAMS_DISPLAY,
            streamName = { stream -> technicalNames[stream.index] },
        )

        playbackInfo.text = listOf(
            playMethod,
            videoTracksInfo,
            audioTracksInfo,
        ).joinToString("\n\n")
    }

    // TV build: the row is anchored from the left, hidden buttons simply leave no gap
    private fun updateChapterButtons(hasChapters: Boolean) {
        previousChapterButton.isVisible = hasChapters
        nextChapterButton.isVisible = hasChapters
    }

    private fun setChapterMarkings(chapters: List<ChapterInfo>?, runTimeTicks: Long?) {
        chapterMarkingContainer.removeAllViews()

        if (chapters.isNullOrEmpty() || runTimeTicks == null || runTimeTicks <= 0) {
            playerMenuHelper.chapterMarkings.setMarkings(emptyList())
            return
        }

        val chapterMarkings = chapters.map { ch ->
            val percent = ch.startPositionTicks.toFloat() / runTimeTicks
            val bias = percent.coerceIn(0f, 1f)
            val marking = ChapterMarking(context, bias)
            chapterMarkingContainer.addView(marking.view) // Add view as side effect to avoid another loop
            marking
        }
        playerMenuHelper.chapterMarkings.setMarkings(chapterMarkings)
    }

    private fun buildMediaStreamsInfo(
        mediaStreams: List<MediaStream>,
        @StringRes prefix: Int,
        maxStreams: Int,
        streamSuffix: (MediaStream) -> String = { "" },
        streamName: (MediaStream) -> String? = { it.displayTitle },
    ): String = mediaStreams.joinToString(
        "\n",
        "${fragment.getString(R.string.player_info_heading, fragment.getString(prefix))}\n",
        limit = maxStreams,
        truncated = fragment.getString(R.string.playback_info_and_x_more, mediaStreams.size - maxStreams),
    ) { stream ->
        val title = streamName(stream)?.takeUnless(String::isEmpty)
            ?: fragment.getString(R.string.playback_info_stream_unknown_title)
        val suffix = streamSuffix(stream)
        "- $title$suffix"
    }

    private fun createSubtitlesMenu() = PopupMenu(context, subtitlesButton).apply {
        setOnMenuItemClickListener { clickedItem ->
            // Immediately apply changes to the menu, necessary when direct playing
            // When transcoding, the updated media source will cause the menu to be rebuilt
            clickedItem.isChecked = true

            // The itemId is the MediaStream.index of the track
            val selectedSubtitleStreamIndex = clickedItem.itemId
            fragment.onSubtitleSelected(selectedSubtitleStreamIndex) {
                subtitlesEnabled = selectedSubtitleStreamIndex >= 0
                subtitleTitle = clickedItem.title
                updateSubtitlesButton()
            }
            true
        }
    }

    private fun createAudioStreamsMenu() = PopupMenu(context, audioStreamsButton).apply {
        setOnMenuItemClickListener { clickedItem: MenuItem ->
            // Immediately apply changes to the menu, necessary when direct playing
            // When transcoding, the updated media source will cause the menu to be rebuilt
            clickedItem.isChecked = true

            // The itemId is the MediaStream.index of the track
            fragment.onAudioTrackSelected(clickedItem.itemId) {}
            true
        }
    }

    private fun createSpeedMenu() = PopupMenu(context, settingsButton).apply {
        for (step in SPEED_MENU_STEP_MIN..SPEED_MENU_STEP_MAX) {
            val newSpeed = step * SPEED_MENU_STEP_SIZE
            menu.add(SPEED_MENU_GROUP, step, Menu.NONE, "${DecimalFormat("0.##").format(newSpeed)}×").isChecked = newSpeed == 1f
        }
        menu.setGroupCheckable(SPEED_MENU_GROUP, true, true)
        setOnMenuItemClickListener { clickedItem: MenuItem ->
            fragment.onSpeedSelected(clickedItem.itemId * SPEED_MENU_STEP_SIZE).also { success ->
                if (success) clickedItem.isChecked = true
            }
        }
    }

    private fun createQualityMenu() = PopupMenu(context, settingsButton).apply {
        setOnMenuItemClickListener { item: MenuItem ->
            val newBitrate = item.itemId.takeUnless { bitrate -> bitrate == 0 }
            fragment.onBitrateChanged(newBitrate) {
                // Ignore callback - menu will be recreated if bitrate changes
            }
            true
        }
    }

    private fun createDecoderMenu() = PopupMenu(context, settingsButton).apply {
        menu.add(
            DECODER_MENU_GROUP,
            DecoderType.HARDWARE.ordinal,
            Menu.NONE,
            context.getString(R.string.menu_item_hardware_decoding),
        )
        menu.add(
            DECODER_MENU_GROUP,
            DecoderType.SOFTWARE.ordinal,
            Menu.NONE,
            context.getString(R.string.menu_item_software_decoding),
        )
        menu.setGroupCheckable(DECODER_MENU_GROUP, true, true)

        setOnMenuItemClickListener { clickedItem: MenuItem ->
            val type = DecoderType.values()[clickedItem.itemId]
            fragment.onDecoderSelected(type)
            clickedItem.isChecked = true
            true
        }
    }

    /** TV build: speed, quality, decoder and playback info are gathered behind the settings button. */
    private fun createSettingsMenu() = PopupMenu(context, settingsButton).apply {
        listOf(
            R.string.menu_item_speed,
            R.string.menu_item_quality,
            R.string.menu_item_decoder,
            R.string.menu_item_playback_info,
        ).forEach { title -> menu.add(SETTINGS_MENU_GROUP, title, Menu.NONE, context.getString(title)) }
        setOnMenuItemClickListener { clickedItem: MenuItem ->
            // Opened once this menu is closed, so that its dismissal does not restart the auto-hide
            settingsButton.post { openSetting(clickedItem.itemId) }
            true
        }
    }

    private fun openSetting(setting: Int) {
        val submenu = submenuOf(setting)
        if (submenu == null) {
            playbackInfo.isVisible = !playbackInfo.isVisible
        } else {
            open(submenu, settingsButton, setting)
        }
    }

    private fun submenuOf(setting: Int): PopupMenu? = when (setting) {
        R.string.menu_item_speed -> speedMenu
        R.string.menu_item_quality -> qualityMenu
        R.string.menu_item_decoder -> decoderMenu
        else -> null
    }

    private fun currentSetting(item: MenuItem): CharSequence {
        val choice = submenuOf(item.itemId)?.menu?.checkedTitle() ?: ""
        // « Automatique (1080p) » sur la seule ligne des réglages : dans la liste, on le prendrait pour « 1080p »
        val automaticQuality = item.itemId == R.string.menu_item_quality &&
            choice.toString() == context.getString(R.string.menu_item_auto)
        return if (automaticQuality && watchedSize != null) "$choice ($watchedSize)" else choice
    }

    /** The Android menu only keeps the lines and their choice, the bubble shows them. */
    private fun open(
        popup: PopupMenu,
        anchor: View,
        @StringRes title: Int,
        value: (MenuItem) -> CharSequence = { "" },
        wide: Boolean = false,
    ) {
        fragment.suppressControllerAutoHide(true)
        isEpisodeListShowing = false
        val rows = popup.menu.bubbleRows(value)
        bubble.show(anchor, context.getString(title), rows, wide, onDismiss = ::onMenuDismissed) { id ->
            popup.menu.performIdentifierAction(id, 0)
        }
    }

    fun showEpisodes(
        title: CharSequence,
        labels: List<String>,
        notes: List<String>,
        current: Int,
        onSide: ((Int) -> Unit)? = null,
        onPick: (Int) -> Unit,
    ) {
        val rows = labels.mapIndexed { index, label ->
            val playing = index == current
            val value = if (playing) {
                context.getString(R.string.player_episode_current)
            } else {
                notes.getOrNull(index).orEmpty()
            }
            BubbleRow(index, label, value, playing)
        }
        if (isEpisodeListShowing) bubble.keepOpen()
        val onDismiss = ::onMenuDismissed
        bubble.show(episodesButton, title, rows, wide = true, onDismiss = onDismiss, onSide = onSide, onPick = onPick)
        isEpisodeListShowing = true
    }

    fun dismissMenu() = bubble.dismiss()

    private val hideSeekPreview = Runnable { trickplayHelper.onScrubStop() }

    /** TV build: a skip with the remote does not scrub the time bar, show the thumbnail of the new position. */
    fun previewSeek(positionMs: Long) {
        exoProgress.removeCallbacks(hideSeekPreview)
        // The time bar has no size until the controls have been laid out once
        exoProgress.post {
            trickplayHelper.onScrubMove(positionMs.coerceAtLeast(0))
            exoProgress.postDelayed(hideSeekPreview, SEEK_PREVIEW_DURATION_MS)
        }
    }

    fun updatedSelectedDecoder(type: DecoderType) {
        decoderMenu.menu.findItem(type.ordinal).isChecked = true
    }

    private fun buildMenuItems(
        menu: Menu,
        groupId: Int,
        mediaStreams: List<MediaStream>,
        selectedStream: MediaStream?,
        showNone: Boolean = false,
    ) {
        menu.clear()
        val itemNone = when {
            showNone -> menu.add(groupId, -1, Menu.NONE, fragment.getString(R.string.menu_item_none))
            else -> null
        }
        var selectedItem: MenuItem? = itemNone
        val menuItems = mediaStreams.map { mediaStream ->
            menu.add(groupId, mediaStream.index, Menu.NONE, mediaStream.menuTitle()).also { item ->
                if (mediaStream === selectedStream) {
                    selectedItem = item
                }
            }
        }
        menu.setGroupCheckable(groupId, true, true)
        // Check selected item or first item if possible
        (selectedItem ?: menuItems.firstOrNull())?.isChecked = true
    }

    private fun MediaStream.menuTitle(): String = displayTitle ?: "$language ($codec)"

    /** TV build: the subtitle tracks are listed by their language in plain words. */
    private fun showSubtitleTracks(streams: List<MediaStream>, selected: MediaStream?) {
        val menu = subtitlesMenu.menu
        buildMenuItems(menu, SUBTITLES_MENU_GROUP, streams, selected, true)
        val words = SubtitleWords(
            forced = context.getString(R.string.player_subtitle_forced),
            hearingImpaired = context.getString(R.string.player_subtitle_hearing_impaired),
            unknown = context.getString(R.string.player_subtitle_unknown_language),
        )
        val names = subtitleLabels(streams, words, context.resources.configuration.locales[0])
        names.forEach { (index, name) -> menu.findItem(index)?.title = name }

        subtitleCount = streams.size
        subtitlesEnabled = selected != null
        subtitleTitle = selected?.let { names[it.index] }
        updateSubtitlesButton()
    }

    private fun updateSubtitlesButton() {
        subtitlesButton.isVisible = subtitleCount > 0
        val stateSet = intArrayOf(android.R.attr.state_checked * if (subtitlesEnabled) 1 else -1)
        subtitlesButton.setImageState(stateSet, true)
        subtitleTrackText.isVisible = subtitleCount > 0
        subtitleTrackText.text = subtitleTitle?.takeIf { subtitlesEnabled }
            ?.let { context.getString(R.string.player_subtitles_current, it) }
            ?: context.getString(R.string.player_subtitles_disabled)
    }

    private fun buildQualityMenu(
        menu: Menu,
        maxStreamingBitrate: Int?,
        videoWidth: Int?,
        videoHeight: Int?,
        transcoding: Boolean,
    ) {
        menu.clear()
        watchedSize = qualityOptionsProvider.sizeName(videoWidth, videoHeight).takeUnless { transcoding }
        val options = qualityOptionsProvider.getApplicableQualityOptions(videoWidth, videoHeight)
        options.forEach { option ->
            val title = when (option.maxHeight) {
                0 -> context.getString(R.string.menu_item_auto)
                HEIGHT_4K -> "4K"
                else -> "${option.maxHeight}p"
            }
            menu.add(QUALITY_MENU_GROUP, option.bitrate, Menu.NONE, title)
        }
        menu.setGroupCheckable(QUALITY_MENU_GROUP, true, true)

        val selection = maxStreamingBitrate?.let(menu::findItem) ?: menu[0] // First element is "auto"
        selection.isChecked = true
    }

    fun showControls() = playerMenuHelper.skipMediaSegmentButton.showControls()

    fun onControlsVisibilityChanged(shown: Boolean) =
        playerMenuHelper.skipMediaSegmentButton.onControlsVisibilityChanged(shown)

    val isNextUpShown: Boolean get() = playerMenuHelper.nextUpCard.isShown

    fun dismissNextUp(): Boolean = playerMenuHelper.nextUpCard.dismiss()

    /** Hides the playback information, false when it was not shown. */
    fun dismissPlaybackInfo(): Boolean = playbackInfo.isVisible.also { playbackInfo.isVisible = false }

    private fun onMenuDismissed() {
        isEpisodeListShowing = false
        fragment.suppressControllerAutoHide(false)
        fragment.onPopupDismissed()
    }

    private fun formatBitrate(bitrate: Double): String {
        val (value, unit) = when {
            bitrate > BITRATE_MEGA_BIT -> bitrate / BITRATE_MEGA_BIT to " Mbps"
            bitrate > BITRATE_KILO_BIT -> bitrate / BITRATE_KILO_BIT to " kbps"
            else -> bitrate to " bps"
        }

        // Remove unnecessary trailing zeros
        val formatted = "%.2f".format(Locale.getDefault(), value).removeSuffix(".00")
        return formatted + unit
    }

    companion object {
        private const val SEEK_PREVIEW_DURATION_MS = 1500L
        private const val SUBTITLES_MENU_GROUP = 0
        private const val HEIGHT_4K = 2160
        private const val AUDIO_MENU_GROUP = 1
        private const val SPEED_MENU_GROUP = 2
        private const val QUALITY_MENU_GROUP = 3
        private const val DECODER_MENU_GROUP = 4
        private const val SETTINGS_MENU_GROUP = 5

        private const val MAX_VIDEO_STREAMS_DISPLAY = 3
        private const val MAX_AUDIO_STREAMS_DISPLAY = 5

        private const val BITRATE_MEGA_BIT = 1_000_000
        private const val BITRATE_KILO_BIT = 1_000

        private const val SPEED_MENU_STEP_SIZE = 0.25f
        private const val SPEED_MENU_STEP_MIN = 2 // → 0.5x
        private const val SPEED_MENU_STEP_MAX = 8 // → 2x
    }
}
