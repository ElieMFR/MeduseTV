package org.jellyfin.mobile.player.queue

import androidx.annotation.CheckResult
import androidx.core.net.toUri
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.mobile.player.PlayerException
import org.jellyfin.mobile.player.PlayerViewModel
import org.jellyfin.mobile.player.deviceprofile.DeviceProfileBuilder
import org.jellyfin.mobile.player.fallbackFlags
import org.jellyfin.mobile.player.reencodeBitrate
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.jellyfin.mobile.player.interaction.PlayerWebPreferences
import org.jellyfin.mobile.player.source.ExternalSubtitleStream
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.player.source.MediaSourceResolver
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.mobile.player.ui.PlayState
import org.jellyfin.mobile.player.ui.isLiveChannel
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.systemApi
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.api.client.extensions.videosApi
import org.jellyfin.sdk.api.operations.VideosApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaProtocol
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.extensions.ticks
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.component.inject
import timber.log.Timber
import java.util.UUID
import kotlin.time.Duration

class QueueManager(
    private val viewModel: PlayerViewModel,
) : KoinComponent {
    private val apiClient: ApiClient = get()
    private val videosApi: VideosApi = apiClient.videosApi
    private val mediaSourceResolver: MediaSourceResolver by inject()
    private val deviceProfileBuilder: DeviceProfileBuilder by inject()
    private val deviceProfile = deviceProfileBuilder.getDeviceProfile()

    private var currentQueue: List<UUID> = emptyList()
    private var currentQueueIndex: Int = 0

    /** TV build: set when the queue is the list of live channels or of replay programs. */
    var zapKind: ZapKind? = null
        private set

    // TV build: the video just loaded, whose channels, programs or season are still to be listed
    private var loadedItem: BaseItemDto? = null

    private var playbackRetries = 0

    // TV build: true while another element of the queue is being loaded
    var switchingItem = false
        private set

    /** TV build: pause between two tries when the server cannot be reached. */
    internal var serverRetryDelayMs = SERVER_RETRY_DELAY_MS
    private var lastPlaybackError = 0L

    /** TV build: au lancement, la liste des chaînes ou des programmes est prise même si elle arrive tard. */
    internal var queueTimeoutMs = QUEUE_TIMEOUT_MS

    // TV build: débit d'avant la baisse imposée par une vidéo refusée, rendu à la vidéo suivante
    private var loweredForRefusal = false
    private var bitrateBeforeRefusal: Int? = null

    private val _currentMediaSource: MutableLiveData<JellyfinMediaSource> = MutableLiveData()
    val currentMediaSource: LiveData<JellyfinMediaSource>
        get() = _currentMediaSource

    fun getCurrentMediaSourceOrNull(): JellyfinMediaSource? = currentMediaSource.value

    /**
     * Handle initial playback options from fragment.
     * Start of a playback session that can contain one or multiple played videos.
     *
     * @return an error of type [PlayerException] or null on success.
     */
    suspend fun initializePlaybackQueue(
        playOptions: PlayOptions,
        preferences: PlayerWebPreferences? = null,
        chosenBitrate: Int? = null,
    ): PlayerException? {
        viewModel.startSession(playOptions.syncPlayId)
        currentQueue = playOptions.ids
        currentQueueIndex = playOptions.startIndex
        zapKind = null
        loweredForRefusal = false
        resetPlaybackFallback()

        val itemId = when {
            currentQueue.isNotEmpty() -> currentQueue[currentQueueIndex]
            else -> playOptions.mediaSourceId?.toUUIDOrNull()
        } ?: return PlayerException.InvalidPlayOptions()

        // TV build: the quality last chosen in the player wins over the one of the web settings
        val maxStreamingBitrate = chosenBitrate ?: preferences?.let {
            withContext(Dispatchers.IO) {
                runCatching {
                    val endpoint by apiClient.systemApi.getEndpointInfo()
                    if (endpoint.isInNetwork) it.maxStreamingBitrateLocal
                    else it.maxStreamingBitrateRemote
                }
            }.getOrNull()
        }

        val error = showingWait {
            startRemotePlayback(
                itemId = itemId,
                mediaSourceId = playOptions.mediaSourceId,
                maxStreamingBitrate = maxStreamingBitrate,
                startTime = initialPosition(playOptions),
                audioStreamIndex = playOptions.audioStreamIndex,
                subtitleStreamIndex = playOptions.subtitleStreamIndex,
                playWhenReady = true,
            )
        }
        if (error == null) completeChannelQueue(loadedItem, queueTimeoutMs)
        return error
    }

    /**
     * Play a specific media item specified by [itemId] and [mediaSourceId].
     *
     * @return an error of type [PlayerException] or null on success.
     */
    private suspend fun startRemotePlayback(
        itemId: UUID,
        mediaSourceId: String?,
        maxStreamingBitrate: Int?,
        startTime: Duration? = null,
        audioStreamIndex: Int? = null,
        subtitleStreamIndex: Int? = null,
        playWhenReady: Boolean = true,
        enableDirectPlay: Boolean? = null,
        enableDirectStream: Boolean? = null,
        allowVideoStreamCopy: Boolean? = null,
        keepTracksOf: RemoteJellyfinMediaSource? = null,
    ): PlayerException? {
        // TV build: en direct, le flux redemandé repart au direct : l'ancienne position n'y existe pas
        val replaced = getCurrentMediaSourceOrNull()?.takeIf { it.itemId == itemId }
        val from = startTime.takeUnless { isLiveChannel(replaced?.item) }
        val resolve: suspend (String?, Int?, Int?) -> Result<RemoteJellyfinMediaSource> = { sourceId, audio, subtitle ->
            mediaSourceResolver.resolveMediaSource(
                itemId = itemId,
                mediaSourceId = sourceId,
                deviceProfile = deviceProfile,
                maxStreamingBitrate = maxStreamingBitrate,
                startTime = from,
                audioStreamIndex = audio,
                subtitleStreamIndex = subtitle,
                enableDirectPlay = enableDirectPlay,
                enableDirectStream = enableDirectStream,
                allowVideoStreamCopy = allowVideoStreamCopy,
            )
        }
        val result = if (keepTracksOf == null) {
            resolve(mediaSourceId, audioStreamIndex, subtitleStreamIndex)
        } else {
            resolveKeepingTracks(
                keepTracksOf,
                viewModel.rememberTracks,
                { knownSource(itemId, keepTracksOf) },
                mediaSourceResolver::closeLiveStream,
                resolve,
            )
        }
        result.onSuccess { jellyfinMediaSource ->
            // Ensure transcoding of the current element is stopped
            getCurrentMediaSourceOrNull()?.let { oldMediaSource ->
                // TV build: a server that fails here must not crash the app, the new media is loaded anyway
                try {
                    viewModel.stopTranscoding(oldMediaSource as RemoteJellyfinMediaSource)
                } catch (e: ApiClientException) {
                    Timber.w(e, "Failed to stop the previous transcoding")
                }
            }

            _currentMediaSource.value = jellyfinMediaSource

            // Load new media source
            viewModel.load(jellyfinMediaSource, prepareStreams(jellyfinMediaSource), playWhenReady)
            loadedItem = jellyfinMediaSource.item
        }.onFailure { error ->
            // Should always be of this type, other errors are silently dropped
            return error as? PlayerException
        }
        return null
    }

    /**
     * TV build: the web page sends a channel episode (XFusion) alone, as it has no series id.
     * Its season is its parent folder: the queue becomes the episodes of that folder.
     * Done once the video is loading, so that a slow server does not delay it.
     */
    private suspend fun completeChannelQueue(item: BaseItemDto?, timeoutMs: Long = CHANNEL_SEASON_TIMEOUT_MS) {
        if (item == null) return
        val kind = item.zapKind()
        // A list given by the web page is kept; the replay list is rebuilt to follow from one day to the next
        val alone = currentQueue == listOf(item.id)
        if (!alone && !(kind == ZapKind.REPLAY && zapKind == ZapKind.REPLAY)) return

        val askedQueue = currentQueue
        val askedIndex = currentQueueIndex
        val ids = when {
            kind != null -> zapList(kind, item.id, timeoutMs)
            item.isChannelEpisode() -> channelSeason(item.id, timeoutMs)
            else -> return
        }.map { it.id }
        // Another video was asked for while the server was answering: its list is not this one
        if (currentQueue !== askedQueue || currentQueueIndex != askedIndex) return
        val index = ids.indexOf(item.id)
        if (index < 0) return
        currentQueue = ids
        currentQueueIndex = index
        zapKind = kind
        // The player was drawn without the list: previous, next and list buttons are redone
        viewModel.onQueueCompleted()
    }

    /** TV build: the live channels or the replay programs, empty if the server does not answer in time. */
    private suspend fun zapList(
        kind: ZapKind,
        itemId: UUID,
        timeoutMs: Long = CHANNEL_SEASON_TIMEOUT_MS,
    ): List<BaseItemDto> = try {
        withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.IO) {
                when (kind) {
                    ZapKind.LIVE -> apiClient.liveChannels()
                    ZapKind.REPLAY -> apiClient.replayPrograms(itemId)
                }
            }
        } ?: emptyList<BaseItemDto>().also { Timber.w("The server did not give the channels or programs in time") }
    } catch (e: ApiClientException) {
        Timber.w(e, "Failed to load the channels or programs")
        emptyList()
    }

    /** TV build: episodes of the folder holding [itemId], empty if the server does not answer in time. */
    private suspend fun channelSeason(
        itemId: UUID,
        timeoutMs: Long = CHANNEL_SEASON_TIMEOUT_MS,
    ): List<BaseItemDto> = try {
        withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.IO) {
                val folder = apiClient.libraryApi.getAncestors(itemId).content.firstOrNull()
                folder?.let { episodesIn(it.id) }.orEmpty()
            }
        } ?: emptyList<BaseItemDto>().also { Timber.w("The server did not give the season of a channel episode in time") }
    } catch (e: ApiClientException) {
        Timber.w(e, "Failed to load the season of a channel episode")
        emptyList()
    }

    private suspend fun episodesIn(folderId: UUID): List<BaseItemDto> =
        apiClient.itemsApi.getItems(parentId = folderId).content.items
            .filter { it.type == BaseItemKind.EPISODE }
            .sortedBy { it.indexNumber }

    /** TV build: episodes of a season folder of a channel, empty if the server does not answer in time. */
    private suspend fun folderEpisodes(folderId: UUID): List<BaseItemDto> = try {
        withTimeoutOrNull(CHANNEL_SEASON_TIMEOUT_MS) {
            withContext(Dispatchers.IO) { episodesIn(folderId) }
        }.orEmpty()
    } catch (e: ApiClientException) {
        Timber.w(e, "Failed to load the season of a channel")
        emptyList()
    }

    /**
     * TV build: les pistes d'une vidéo avant de demander sa lecture, pour ne la demander qu'une fois.
     * Null quand on ne peut pas le savoir d'avance : chaîne en direct, rien à garder ou serveur en panne.
     */
    private suspend fun knownSource(itemId: UUID, previous: RemoteJellyfinMediaSource): MediaSourceInfo? {
        if (isLiveChannel(previous.item)) return null
        return try {
            val sources = withContext(Dispatchers.IO) { apiClient.userLibraryApi.getItem(itemId).content.mediaSources }
                .orEmpty()
            sources.find { it.id?.toUUIDOrNull() == itemId } ?: sources.firstOrNull()
        } catch (e: ApiClientException) {
            Timber.w(e, "Failed to load the tracks of the next item")
            null
        }
    }

    /**
     * Reinitialize current media source without changing settings
     */
    fun tryRestartPlayback(playWhenReady: Boolean = true) {
        with(getCurrentMediaSourceOrNull()) {
            when (this) {
                is RemoteJellyfinMediaSource -> prepareStreams(this)
                null -> return
            }.let {
                viewModel.load(this, it, playWhenReady)
            }
        }
    }

    private fun resetPlaybackFallback() {
        playbackRetries = 0
        lastPlaybackError = 0L
        viewModel.cancelFallbackRetry()
    }

    /**
     * Retry playback with progressively degraded settings to work around source errors.
     *
     * Retry 1: no constraints — lets the server decide freely.
     * Retry 2: disable direct play, allowing the server to fall back to direct stream.
     * Retry 3: disable direct stream too, forcing the server to transcode.
     *
     * @param startPosition The position at which to resume playback after the retry.
     * @param videoDecoderFailed TV build: the device's video decoder refused the stream, so the server must re-encode the video at once.
     * @return true if a retry was initiated, false if retries are exhausted or not applicable.
     */
    suspend fun restartPlaybackWithFallback(startPosition: Duration, videoDecoderFailed: Boolean = false): Boolean {
        val currentMediaSource = getCurrentMediaSourceOrNull() as? RemoteJellyfinMediaSource ?: return false

        val now = System.currentTimeMillis()
        if (playbackRetries > 0 && now - lastPlaybackError > PLAYBACK_RETRY_RESET_MS) {
            Timber.i("Playback stabilized, resetting retry count from %d", playbackRetries)
            playbackRetries = 0
        }

        playbackRetries++
        lastPlaybackError = now

        if (playbackRetries > MAX_PLAYBACK_RETRIES) return false

        Timber.i("Retrying playback (attempt %d of %d)", playbackRetries, MAX_PLAYBACK_RETRIES)

        // If already transcoding, only retry once (for transient errors); flags are null on
        // retry 1 anyway, so no special-casing needed in the startRemotePlayback call.
        if (currentMediaSource.playMethod == PlayMethod.TRANSCODE && playbackRetries > 1) return false

        val flags = fallbackFlags(playbackRetries, videoDecoderFailed)
        if (videoDecoderFailed && !loweredForRefusal) {
            bitrateBeforeRefusal = currentMediaSource.maxStreamingBitrate
            loweredForRefusal = true
        }

        suspend fun restart(): PlayerException? = startRemotePlayback(
            itemId = currentMediaSource.itemId,
            mediaSourceId = currentMediaSource.id,
            maxStreamingBitrate = if (videoDecoderFailed) {
                reencodeBitrate(currentMediaSource.maxStreamingBitrate, currentMediaSource.sourceInfo.bitrate)
            } else {
                currentMediaSource.maxStreamingBitrate
            },
            startTime = startPosition,
            audioStreamIndex = currentMediaSource.selectedAudioStreamIndex,
            subtitleStreamIndex = currentMediaSource.selectedSubtitleStreamIndex,
            playWhenReady = true,
            enableDirectPlay = flags.directPlay,
            enableDirectStream = flags.directStream,
            allowVideoStreamCopy = flags.allowVideoStreamCopy,
        )

        // TV build: the server is waited for without degrading the quality
        return waitingForServer(attempt = ::restart) == null
    }

    /** TV build: an unreachable server is given a few seconds to come back before [attempt] is given up. */
    private suspend fun waitingForServer(
        onRetry: () -> Unit = {},
        attempt: suspend () -> PlayerException?,
    ): PlayerException? {
        var error = attempt()
        var waits = 0
        while (error is PlayerException.NetworkFailure && waits < MAX_SERVER_WAITS) {
            onRetry()
            delay(serverRetryDelayMs)
            waits++
            error = attempt()
        }
        return error
    }

    /** TV build: le rond d'attente reste à l'écran tant que le serveur prépare la vidéo. */
    private suspend fun <T> showingWait(block: suspend () -> T): T {
        viewModel.onSwitching(true)
        return try {
            block()
        } finally {
            viewModel.onSwitching(false)
        }
    }

    /**
     * Change the maximum bitrate to the specified value.
     */
    suspend fun changeBitrate(bitrate: Int?): Boolean {
        val currentMediaSource = getCurrentMediaSourceOrNull() as? RemoteJellyfinMediaSource ?: return false

        // Bitrate didn't change, ignore
        if (currentMediaSource.maxStreamingBitrate == bitrate) {
            // TV build: ce débit est maintenant un choix, il reste pour les vidéos suivantes
            loweredForRefusal = false
            return true
        }

        val currentPlayState = viewModel.getStateAndPause() ?: return false

        val error = showingWait {
            startRemotePlayback(
                itemId = currentMediaSource.itemId,
                mediaSourceId = currentMediaSource.id,
                maxStreamingBitrate = bitrate,
                startTime = currentPlayState.position,
                audioStreamIndex = currentMediaSource.selectedAudioStreamIndex,
                subtitleStreamIndex = currentMediaSource.selectedSubtitleStreamIndex,
                playWhenReady = currentPlayState.playWhenReady,
            )
        }
        return keepPlayingOnFailure(error, currentPlayState).also { changed -> if (changed) loweredForRefusal = false }
    }

    /**
     * TV build: a change of track or quality that fails says so and goes on with the playback as it was.
     *
     * @return true if the change was made.
     */
    private fun keepPlayingOnFailure(error: PlayerException?, playState: PlayState): Boolean {
        if (error == null) return true
        viewModel.showError(error)
        if (playState.playWhenReady) viewModel.play()
        return false
    }

    // TV build: les chaînes bouclent, de la dernière à la première et inversement
    private val loops: Boolean get() = zapKind == ZapKind.LIVE && currentQueue.size > 1

    fun hasPrevious(): Boolean = loops || (currentQueue.isNotEmpty() && currentQueueIndex > 0)

    fun hasNext(): Boolean = loops || (currentQueue.isNotEmpty() && currentQueueIndex < currentQueue.lastIndex)

    private fun bitrateForNextVideo(current: RemoteJellyfinMediaSource?): Int? =
        if (loweredForRefusal) bitrateBeforeRefusal else current?.maxStreamingBitrate

    /** TV build: details of the following element of the queue, null if there is none or the server does not answer. */
    suspend fun getNextItem(): BaseItemDto? {
        val itemId = currentQueue.getOrNull(currentQueueIndex + 1) ?: return null
        return try {
            withContext(Dispatchers.IO) { apiClient.userLibraryApi.getItem(itemId).content }
        } catch (e: ApiClientException) {
            Timber.w(e, "Failed to load the next item")
            null
        }
    }

    /**
     * TV build: what the list of the player shows: episodes of the season, live channels or replay programs.
     * Empty for anything else or if the server does not answer.
     */
    suspend fun getSeasonEpisodes(): List<BaseItemDto> {
        val item = getCurrentMediaSourceOrNull()?.item ?: return emptyList()
        item.zapKind()?.let { return zapList(it, item.id) }
        // The season of a channel episode is its parent folder
        if (item.isChannelEpisode()) return channelSeason(item.id)
        return seriesEpisodes(item.seriesId ?: return emptyList(), item.seasonId ?: return emptyList())
    }

    private suspend fun seriesEpisodes(seriesId: UUID, seasonId: UUID): List<BaseItemDto> = try {
        withContext(Dispatchers.IO) {
            apiClient.tvShowsApi.getEpisodes(seriesId = seriesId, seasonId = seasonId, isMissing = false)
                .content.items
        }
    } catch (e: ApiClientException) {
        Timber.w(e, "Failed to load the episodes")
        emptyList()
    }

    /** TV build: seasons of the series of the video being played, empty if they cannot be listed. */
    suspend fun getSeasons(): List<BaseItemDto> {
        val item = getCurrentMediaSourceOrNull()?.item ?: return emptyList()
        if (item.zapKind() != null) return emptyList()
        return try {
            withTimeoutOrNull(CHANNEL_SEASON_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    if (item.isChannelEpisode()) {
                        channelSeasons(item.id)
                    } else {
                        item.seriesId?.let { apiClient.tvShowsApi.getSeasons(seriesId = it, isMissing = false) }
                            ?.content?.items.orEmpty()
                    }
                }
            }.orEmpty()
        } catch (e: ApiClientException) {
            Timber.w(e, "Failed to load the seasons")
            emptyList()
        }
    }

    /** A channel has no series: the seasons are the numbered folders beside the one holding the episode. */
    private suspend fun channelSeasons(itemId: UUID): List<BaseItemDto> {
        val folders = apiClient.libraryApi.getAncestors(itemId).content
        // Episodes without season folders: the folders above would be other series
        if (folders.firstOrNull()?.indexNumber == null) return emptyList()
        val series = folders.getOrNull(1) ?: return emptyList()
        return apiClient.itemsApi.getItems(parentId = series.id).content.items
            .filter { it.indexNumber != null }
            .sortedBy { it.indexNumber }
    }

    /** TV build: where the season of the video being played is in [seasons], -1 if it is not there. */
    fun currentSeasonIndex(seasons: List<BaseItemDto>): Int {
        val item = getCurrentMediaSourceOrNull()?.item ?: return -1
        val byId = seasons.indexOfFirst { it.id == item.seasonId }
        if (byId >= 0) return byId
        val number = item.parentIndexNumber ?: return -1
        return seasons.indexOfFirst { it.indexNumber == number }
    }

    /** TV build: episodes of another [season] of the series being played. */
    suspend fun getEpisodesOf(season: BaseItemDto): List<BaseItemDto> {
        val item = getCurrentMediaSourceOrNull()?.item ?: return emptyList()
        if (item.isChannelEpisode()) return folderEpisodes(season.id)
        return seriesEpisodes(item.seriesId ?: return emptyList(), season.id)
    }

    /**
     * TV build: play [episode], chosen in the list of its season, from where it was left.
     *
     * @return true if the episode is playing.
     */
    suspend fun playEpisode(episode: BaseItemDto, season: List<BaseItemDto>): Boolean {
        val bitrate = bitrateForNextVideo(getCurrentMediaSourceOrNull() as? RemoteJellyfinMediaSource)
        val previousQueue = currentQueue
        val previousIndex = currentQueueIndex
        // A later season chosen in the list: what was queued before it does not follow it
        val number = getCurrentMediaSourceOrNull()?.item?.parentIndexNumber ?: 0
        val later = episode.id !in currentQueue && (episode.parentIndexNumber ?: 0) > number
        val queue = queueForEpisode(if (later) emptyList() else currentQueue, season.map { it.id }, episode.id)
        currentQueue = queue.ids
        resetPlaybackFallback()

        val resumeTicks = episode.userData?.playbackPositionTicks?.takeIf { it > 0 }
        val playing = playQueueItem(queue.index, bitrate, resumePosition(resumeTicks?.ticks))
        if (!playing) {
            currentQueue = previousQueue
            currentQueueIndex = previousIndex
        }
        return playing
    }

    suspend fun previous(): Boolean {
        // TV build: a second request made while the first one loads must not skip an element
        if (switchingItem) return true
        if (!hasPrevious()) return false

        val currentMediaSource = getCurrentMediaSourceOrNull() as? RemoteJellyfinMediaSource ?: return false

        resetPlaybackFallback()

        val index = (currentQueueIndex - 1).mod(currentQueue.size)
        return playQueueItem(index, bitrateForNextVideo(currentMediaSource))
    }

    suspend fun next(): Boolean {
        if (switchingItem) return true
        if (!hasNext()) return false

        resetPlaybackFallback()

        return when (val currentMediaSource = getCurrentMediaSourceOrNull()) {
            is RemoteJellyfinMediaSource -> playQueueItem(
                (currentQueueIndex + 1) % currentQueue.size,
                bitrateForNextVideo(currentMediaSource),
            )
            null -> false
        }
    }

    /**
     * TV build: redemande la chaîne en direct qui s'est arrêtée.
     *
     * @return true si elle joue de nouveau.
     */
    suspend fun reloadChannel(): Boolean {
        if (switchingItem) return true
        if (currentQueueIndex !in currentQueue.indices) return false
        resetPlaybackFallback()
        val current = getCurrentMediaSourceOrNull() as? RemoteJellyfinMediaSource
        return playQueueItem(currentQueueIndex, bitrateForNextVideo(current))
    }

    /**
     * Play another element of the queue. On failure the position in the queue is kept and the error is shown.
     *
     * @return true if the element is playing.
     */
    private suspend fun playQueueItem(index: Int, maxStreamingBitrate: Int?, startTime: Duration? = null): Boolean {
        val previousIndex = currentQueueIndex
        // Updated first: observers of the new media source read hasNext()
        currentQueueIndex = index
        switchingItem = true
        viewModel.onSwitching(true)
        val error = try {
            waitingForServer(viewModel::onSwitchRetry) {
                startRemotePlayback(
                    itemId = currentQueue[index],
                    mediaSourceId = null,
                    maxStreamingBitrate = maxStreamingBitrate,
                    startTime = startTime,
                    keepTracksOf = getCurrentMediaSourceOrNull() as? RemoteJellyfinMediaSource,
                )
            }
        } finally {
            switchingItem = false
            viewModel.onSwitching(false)
        }
        if (error != null) {
            currentQueueIndex = previousIndex
            viewModel.showError(error)
            resumeAfterFailedSwitch()
        } else {
            completeChannelQueue(loadedItem)
        }
        return error == null
    }

    /**
     * TV build: the request cancelled the recovery of the current element, or made its end be ignored.
     * A stopped player is recovered again, a finished video leaves the player as it would have.
     */
    private fun resumeAfterFailedSwitch() {
        val player = viewModel.playerOrNull ?: return
        when (player.playbackState) {
            Player.STATE_IDLE -> player.playerError?.let(viewModel::onPlayerError)
            Player.STATE_ENDED -> when {
                isLiveChannel(getCurrentMediaSourceOrNull()?.item) -> viewModel.onChannelLost()
                viewModel.askStillWatching.value != true -> viewModel.stopWatching()
            }
        }
    }

    /**
     * Builds the [MediaSource] to be played by ExoPlayer.
     *
     * @param source The [JellyfinMediaSource] object containing all necessary info about the item to be played.
     * @return A [MediaSource]. This can be the media stream of the correct type for the playback method or
     * a [MergingMediaSource] containing the mentioned media stream and all external subtitle streams.
     */
    @CheckResult
    private fun prepareStreams(source: RemoteJellyfinMediaSource): MediaSource {
        val subtitleConfigurations = createExternalSubtitleMediaSources(source)
        return createVideoMediaSource(source, subtitleConfigurations)
    }

    /**
     * Builds the [MediaSource] for the main media stream (video/audio/embedded subs).
     *
     * @param source The [JellyfinMediaSource] object containing all necessary info about the item to be played.
     * @return A [MediaSource]. The type of MediaSource depends on the playback method/protocol.
     */
    @CheckResult
    private fun createVideoMediaSource(
        source: JellyfinMediaSource,
        externalSubtitleConfigurations: List<MediaItem.SubtitleConfiguration>
    ): MediaSource {
        val sourceInfo = source.sourceInfo
        val (url, forcedMimeType) = when (source.playMethod) {
            PlayMethod.DIRECT_PLAY -> {
                when (sourceInfo.protocol) {
                    MediaProtocol.FILE -> {
                        val url = videosApi.getVideoStreamUrl(
                            itemId = source.itemId,
                            static = true,
                            playSessionId = source.playSessionId,
                            mediaSourceId = source.id,
                            deviceId = apiClient.deviceInfo.id,
                        )

                        url to null
                    }
                    MediaProtocol.HTTP -> {
                        val url = requireNotNull(sourceInfo.path)

                        url to httpStreamMimeType(sourceInfo.container, url)
                    }
                    else -> throw IllegalArgumentException("Unsupported protocol ${sourceInfo.protocol}")
                }
            }
            PlayMethod.DIRECT_STREAM -> {
                val container = requireNotNull(sourceInfo.container) { "Missing direct stream container" }
                val url = videosApi.getVideoStreamByContainerUrl(
                    itemId = source.itemId,
                    container = container,
                    playSessionId = source.playSessionId,
                    mediaSourceId = source.id,
                    deviceId = apiClient.deviceInfo.id,
                )

                url to null
            }
            PlayMethod.TRANSCODE -> {
                val transcodingPath = requireNotNull(sourceInfo.transcodingUrl) { "Missing transcode URL" }
                val protocol = sourceInfo.transcodingSubProtocol
                require(protocol == MediaStreamProtocol.HLS) { "Unsupported transcode protocol '$protocol'" }
                val transcodingUrl = apiClient.createUrl(transcodingPath)

                transcodingUrl to MimeTypes.APPLICATION_M3U8
            }
        }

        // DefaultMediaSourceFactory
        val factory = get<MediaSource.Factory>()

        val mediaItem = MediaItem.Builder()
            .setMediaId(source.itemId.toString())
            .setUri(url)
            .setMimeType(forcedMimeType)
            .setSubtitleConfigurations(externalSubtitleConfigurations)
            .build()

        return factory.createMediaSource(mediaItem)
    }

    /**
     * Creates [MediaSource]s for all external subtitle streams in the [JellyfinMediaSource].
     *
     * @param source The [JellyfinMediaSource] object containing all necessary info about the item to be played.
     * @return The parsed MediaSources for the subtitles.
     */
    @CheckResult
    private fun createExternalSubtitleMediaSources(
        source: JellyfinMediaSource,
    ): List<MediaItem.SubtitleConfiguration> {
        return source.externalSubtitleStreams.map { stream ->
            val uri = apiClient.createUrl(stream.deliveryUrl).toUri()
            MediaItem.SubtitleConfiguration.Builder(uri).apply {
                setId("${ExternalSubtitleStream.ID_PREFIX}${stream.index}")
                setLabel(stream.displayTitle)
                setMimeType(stream.mimeType)
                setLanguage(stream.language)
            }.build()
        }.toList()
    }

    /**
     * Switch to the specified [audio stream][stream] and restart playback, for example while transcoding.
     *
     * @return true if playback was restarted with the new selection.
     */
    suspend fun selectAudioStreamAndRestartPlayback(stream: MediaStream): Boolean {
        require(stream.type == MediaStreamType.AUDIO)
        val currentPlayState = viewModel.getStateAndPause() ?: return false
        resetPlaybackFallback()

        val error = when (val currentMediaSource = getCurrentMediaSourceOrNull()) {
            is RemoteJellyfinMediaSource -> showingWait {
                startRemotePlayback(
                    itemId = currentMediaSource.itemId,
                    mediaSourceId = currentMediaSource.id,
                    maxStreamingBitrate = currentMediaSource.maxStreamingBitrate,
                    startTime = currentPlayState.position,
                    audioStreamIndex = stream.index,
                    subtitleStreamIndex = currentMediaSource.selectedSubtitleStreamIndex,
                    playWhenReady = currentPlayState.playWhenReady,
                )
            }
            null -> return false
        }
        return keepPlayingOnFailure(error, currentPlayState)
    }

    /**
     * Switch to the specified [subtitle stream][stream] and restart playback,
     * for example because the selected subtitle has to be encoded into the video.
     *
     * @param stream The subtitle stream to select, or null to disable subtitles.
     * @return true if playback was restarted with the new selection.
     */
    suspend fun selectSubtitleStreamAndRestartPlayback(stream: MediaStream?): Boolean {
        require(stream == null || stream.type == MediaStreamType.SUBTITLE)
        val currentPlayState = viewModel.getStateAndPause() ?: return false
        resetPlaybackFallback()

        val error = when (val mediaSource = getCurrentMediaSourceOrNull()) {
            is RemoteJellyfinMediaSource -> showingWait {
                startRemotePlayback(
                    itemId = mediaSource.itemId,
                    mediaSourceId = mediaSource.id,
                    maxStreamingBitrate = mediaSource.maxStreamingBitrate,
                    startTime = currentPlayState.position,
                    audioStreamIndex = mediaSource.selectedAudioStreamIndex,
                    subtitleStreamIndex = stream?.index ?: -1, // -1 disables subtitles, null would select the default subtitle
                    playWhenReady = currentPlayState.playWhenReady,
                )
            }
            null -> return false
        }
        return keepPlayingOnFailure(error, currentPlayState)
    }

    companion object {
        private const val MAX_PLAYBACK_RETRIES = 3
        private const val PLAYBACK_RETRY_RESET_MS = 30_000L
        private const val CHANNEL_SEASON_TIMEOUT_MS = 5_000L
        private const val QUEUE_TIMEOUT_MS = 60_000L
        private const val SERVER_RETRY_DELAY_MS = 4_000L
        private const val MAX_SERVER_WAITS = 4
    }
}
