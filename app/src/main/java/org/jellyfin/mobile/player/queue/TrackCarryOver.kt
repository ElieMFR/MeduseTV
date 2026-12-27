package org.jellyfin.mobile.player.queue

import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType

/** Which tracks the user wants to keep from one video to the next (settings of the Jellyfin account). */
internal data class RememberTracks(val audio: Boolean, val subtitles: Boolean)

/** Asks the server for the video: media source id, audio stream index, subtitle stream index. */
internal typealias ResolveTracks = suspend (String?, Int?, Int?) -> Result<RemoteJellyfinMediaSource>

/**
 * TV build: the next video starts with the sound and subtitles chosen on the previous one, as with the
 * web player. Its playback is asked once, when [known] tells its tracks beforehand. Otherwise a second request
 * is made when they differ from what the server picked by itself.
 */
internal suspend fun resolveKeepingTracks(
    previous: RemoteJellyfinMediaSource?,
    remember: RememberTracks,
    known: suspend () -> MediaSourceInfo?,
    release: suspend (liveStreamId: String) -> Unit = {},
    resolve: ResolveTracks,
): Result<RemoteJellyfinMediaSource> {
    if (previous == null) return resolve(null, null, null)
    val wanted = remember.audio && previous.selectedAudioStream != null || remember.subtitles

    val source = if (wanted) known()?.takeIf { !it.mediaStreams.isNullOrEmpty() } else null
    if (source != null) return resolveKnownTracks(previous, remember, source, resolve)

    val first = resolve(null, null, null)
    val next = first.getOrNull() ?: return first
    val (audio, subtitle) = keptTracks(previous, remember, next.audioStreams, next.subtitleStreams)

    val keptAudio = audio ?: next.selectedAudioStreamIndex
    val keptSubtitle = subtitle ?: next.selectedSubtitleStreamIndex
    if (keptAudio == next.selectedAudioStreamIndex && keptSubtitle == next.selectedSubtitleStreamIndex) return first

    // If this second request fails, the video still plays with the tracks of the server
    val second = resolve(next.sourceInfo.id, keptAudio, keptSubtitle)
    if (second.isFailure) return first
    // A live channel was opened by each request: the first opening is given back to the server
    next.liveStreamId?.let { release(it) }
    return second
}

/** The tracks of [source] are known: they are asked for at once. */
private suspend fun resolveKnownTracks(
    previous: RemoteJellyfinMediaSource,
    remember: RememberTracks,
    source: MediaSourceInfo,
    resolve: ResolveTracks,
): Result<RemoteJellyfinMediaSource> {
    val streams = source.mediaStreams.orEmpty()
    val (audio, subtitle) = keptTracks(
        previous,
        remember,
        streams.filter { it.type == MediaStreamType.AUDIO },
        streams.filter { it.type == MediaStreamType.SUBTITLE },
    )
    if (audio == null && subtitle == null) return resolve(null, null, null)
    // If the server refuses these tracks, the video still plays with its own ones
    return resolve(source.id, audio, subtitle).takeIf { it.isSuccess } ?: resolve(null, null, null)
}

/** Indexes of the tracks to ask for, null when the server is left to choose. */
private fun keptTracks(
    previous: RemoteJellyfinMediaSource,
    remember: RememberTracks,
    audioStreams: List<MediaStream>,
    subtitleStreams: List<MediaStream>,
): Pair<Int?, Int?> {
    val audio = previous.selectedAudioStream
        ?.takeIf { remember.audio }
        ?.let { matchingStream(it, audioStreams) }
        ?.index
    val subtitle = when {
        !remember.subtitles -> null
        previous.selectedSubtitleStream == null -> NO_SUBTITLES
        else -> matchingStream(previous.selectedSubtitleStream!!, subtitleStreams)?.index
    }
    return audio to subtitle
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
