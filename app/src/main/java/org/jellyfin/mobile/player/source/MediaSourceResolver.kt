package org.jellyfin.mobile.player.source

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.mobile.player.PlayerException
import org.jellyfin.mobile.player.queue.isWebFileOverLimit
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.mediaInfoApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.api.operations.MediaInfoApi
import org.jellyfin.sdk.api.operations.UserLibraryApi
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.PlaybackInfoDto
import org.jellyfin.sdk.model.extensions.inWholeTicks
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID
import kotlin.time.Duration

class MediaSourceResolver(
    private val apiClient: ApiClient,
    private val directPlayCheck: DirectPlayCheck,
) {
    private val mediaInfoApi: MediaInfoApi = apiClient.mediaInfoApi
    private val userLibraryApi: UserLibraryApi = apiClient.userLibraryApi

    @Suppress("ReturnCount")
    /** Gives back an opened live stream that is not played, the playback goes on if the server refuses. */
    suspend fun closeLiveStream(liveStreamId: String) {
        try {
            withContext(Dispatchers.IO) { mediaInfoApi.closeLiveStream(liveStreamId) }
        } catch (e: ApiClientException) {
            Timber.w(e, "Failed to close the unused live stream")
        }
    }

    suspend fun resolveMediaSource(
        itemId: UUID,
        mediaSourceId: String? = null,
        deviceProfile: DeviceProfile? = null,
        maxStreamingBitrate: Int? = null,
        startTime: Duration? = null,
        audioStreamIndex: Int? = null,
        subtitleStreamIndex: Int? = null,
        autoOpenLiveStream: Boolean = true,
        enableDirectPlay: Boolean? = null,
        enableDirectStream: Boolean? = null,
        allowVideoStreamCopy: Boolean? = null,
    ): Result<RemoteJellyfinMediaSource> {
        // Load media source info
        val playSessionId: String
        val mediaSourceInfo: MediaSourceInfo = try {
            val response = withContext(Dispatchers.IO) {
                mediaInfoApi.getPostedPlaybackInfo(
                    itemId = itemId,
                    data = PlaybackInfoDto(
                        // The server filters media sources by this id and returns none when it matches
                        // nothing. For most items the media source id equals the item id, but for Live TV
                        // it is the tuner's stream id, so only substitute the item id when stream indices
                        // are actually requested - otherwise the response would come back empty.
                        // https://github.com/jellyfin/jellyfin/blob/9a35fd673203cfaf0098138b2768750f4818b3ab/Jellyfin.Api/Helpers/MediaInfoHelper.cs#L196-L201
                        mediaSourceId = mediaSourceId ?: itemId.toString().replace("-", "").takeIf {
                            audioStreamIndex != null || subtitleStreamIndex != null
                        },
                        deviceProfile = deviceProfile,
                        maxStreamingBitrate = maxStreamingBitrate,
                        startTimeTicks = startTime?.inWholeTicks,
                        audioStreamIndex = audioStreamIndex,
                        subtitleStreamIndex = subtitleStreamIndex,
                        autoOpenLiveStream = autoOpenLiveStream,
                        enableDirectPlay = enableDirectPlay,
                        enableDirectStream = enableDirectStream,
                        allowVideoStreamCopy = allowVideoStreamCopy,
                    ),
                ).content
            }

            playSessionId = response.playSessionId ?: return Result.failure(PlayerException.UnsupportedContent())

            response.mediaSources.let { sources ->
                sources.find { source -> source.id?.toUUIDOrNull() == itemId } ?: sources.firstOrNull()
            } ?: return Result.failure(PlayerException.UnsupportedContent())
        } catch (e: ApiClientException) {
            Timber.e(e, "Failed to load media source $itemId")
            return Result.failure(PlayerException.NetworkFailure(e))
        }

        // TV build: un fichier que le lecteur intégré ne saurait pas ouvrir est réemballé par le serveur, et un fichier
        // donné par une adresse web trop lourd pour la qualité choisie est converti : le serveur ne le fait pas seul
        if (enableDirectPlay != false && mediaSourceInfo.supportsDirectPlay &&
            (isWebFileOverLimit(mediaSourceInfo, maxStreamingBitrate) ||
                directPlayCheck.needsRepackaging(itemId, mediaSourceInfo))
        ) {
            Timber.i("$itemId cannot be played as it is, asking the server to convert it")
            return resolveMediaSource(
                itemId = itemId,
                mediaSourceId = mediaSourceId,
                deviceProfile = deviceProfile,
                maxStreamingBitrate = maxStreamingBitrate,
                startTime = startTime,
                audioStreamIndex = audioStreamIndex,
                subtitleStreamIndex = subtitleStreamIndex,
                autoOpenLiveStream = autoOpenLiveStream,
                enableDirectPlay = false,
                enableDirectStream = false,
            )
        }

        return createMediaSource(
            itemId = itemId,
            sourceInfo = mediaSourceInfo,
            playSessionId = playSessionId,
            maxStreamingBitrate = maxStreamingBitrate,
            playbackDetails = PlaybackDetails(startTime, audioStreamIndex, subtitleStreamIndex),
        )
    }

    private suspend fun createMediaSource(
        itemId: UUID,
        sourceInfo: MediaSourceInfo,
        playSessionId: String,
        maxStreamingBitrate: Int?,
        playbackDetails: PlaybackDetails,
    ): Result<RemoteJellyfinMediaSource> {
        // Load additional item info if possible

        val item = try {
            withContext(Dispatchers.IO) {
                userLibraryApi.getItem(itemId).content
            }
        } catch (e: ApiClientException) {
            Timber.e(e, "Failed to load item for media source $itemId")
            null
        }

        // Create JellyfinMediaSource
        return try {
            val source = RemoteJellyfinMediaSource(
                itemId = itemId,
                item = item,
                sourceInfo = sourceInfo,
                playSessionId = playSessionId,
                liveStreamId = sourceInfo.liveStreamId,
                maxStreamingBitrate = maxStreamingBitrate,
                playbackDetails = playbackDetails,
            )
            Result.success(source)
        } catch (e: IllegalArgumentException) {
            Timber.e(e, "Cannot create JellyfinMediaSource")
            Result.failure(PlayerException.UnsupportedContent(e))
        }
    }
}
