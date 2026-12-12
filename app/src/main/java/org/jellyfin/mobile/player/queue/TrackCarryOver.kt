package org.jellyfin.mobile.player.queue

import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.sdk.model.api.MediaStream

/** Which tracks the user wants to keep from one video to the next (settings of the Jellyfin account). */
internal data class RememberTracks(val audio: Boolean, val subtitles: Boolean)

/** Asks the server for the video: media source id, audio stream index, subtitle stream index. */
internal typealias ResolveTracks = suspend (String?, Int?, Int?) -> Result<RemoteJellyfinMediaSource>

/**
 * TV build: the next video starts with the sound and subtitles chosen on the previous one, as with the
 * web player. A second request is only made when they differ from what the server picked by itself.
 */
internal suspend fun resolveKeepingTracks(
    previous: RemoteJellyfinMediaSource?,
    remember: RememberTracks,
    resolve: ResolveTracks,
): Result<RemoteJellyfinMediaSource> {
    val first = resolve(null, null, null)
    val next = first.getOrNull()
    if (previous == null || next == null) return first

    val audio = previous.selectedAudioStream
        ?.takeIf { remember.audio }
        ?.let { matchingStream(it, next.audioStreams) }
        ?.index
    val subtitle = when {
        !remember.subtitles -> null
        previous.selectedSubtitleStream == null -> NO_SUBTITLES
        else -> matchingStream(previous.selectedSubtitleStream!!, next.subtitleStreams)?.index
    }

    val keptAudio = audio ?: next.selectedAudioStreamIndex
    val keptSubtitle = subtitle ?: next.selectedSubtitleStreamIndex
    if (keptAudio == next.selectedAudioStreamIndex && keptSubtitle == next.selectedSubtitleStreamIndex) return first

    // If this second request fails, the video still plays with the tracks of the server
    return resolve(next.sourceInfo.id, keptAudio, keptSubtitle).takeIf { it.isSuccess } ?: first
}

/** The stream in the same language which looks the most like [previous], null if there is none. */
internal fun matchingStream(previous: MediaStream, candidates: List<MediaStream>): MediaStream? = candidates
    .filter { it.language == previous.language && (it.language != null || it.title == previous.title) }
    .maxByOrNull { candidate ->
        var score = 0
        if (candidate.title == previous.title) score += SCORE_TITLE
        if (candidate.isForced == previous.isForced) score += SCORE_FORCED
        if (candidate.codec == previous.codec) score += SCORE_CODEC
        score
    }

private const val NO_SUBTITLES = -1
private const val SCORE_TITLE = 4
private const val SCORE_FORCED = 2
private const val SCORE_CODEC = 1
