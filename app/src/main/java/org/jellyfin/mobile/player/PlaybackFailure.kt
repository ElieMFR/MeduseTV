package org.jellyfin.mobile.player

import androidx.annotation.StringRes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.video.MediaCodecVideoDecoderException
import org.jellyfin.mobile.R

private val IO_ERRORS =
    PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
private val CONTENT_ERRORS =
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED until PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED

/** TV build: longest wait of a stalled playback after a first server error, whatever is still being tried. */
const val SERVER_GIVE_UP_MS = 20_000L

/** A load error older than this says nothing anymore: a failing load comes back within 13 s (8 s timeout, 5 s pause). */
private const val LOAD_ERROR_VALIDITY_MS = 15_000L

fun isServerError(errorCode: Int): Boolean = errorCode in IO_ERRORS

/** An external subtitle that cannot be loaded does not mean the server stopped serving the video. */
fun isVideoLoadError(trackType: Int, path: String?): Boolean =
    trackType != C.TRACK_TYPE_TEXT && path?.contains("/Subtitles/", ignoreCase = true) != true

/**
 * TV build: tells when a playback is waiting for a failing server, and until when.
 * The wait starts once the playback is stalled after a real error, and only a resumed playback ends it,
 * so that the retries in between cannot postpone the deadline. All times are in milliseconds.
 */
class PlaybackOutage {
    private var stalled = false
    private var lastError: Long? = null
    private var deadline: Long? = null

    /** A load failed, the player may still be playing what it has buffered. Returns the deadline of the wait, if any. */
    fun onLoadError(now: Long): Long? {
        lastError = now
        return update(now)
    }

    /** Nothing left to play: buffering or stopped. Returns the deadline of the wait, if any. */
    fun onStalled(now: Long): Long? {
        stalled = true
        return update(now)
    }

    fun onResumed() {
        stalled = false
        lastError = null
        deadline = null
    }

    private fun update(now: Long): Long? {
        val recentError = lastError?.let { now - it <= LOAD_ERROR_VALIDITY_MS } == true
        if (deadline == null && stalled && recentError) deadline = now + SERVER_GIVE_UP_MS
        return deadline
    }
}

/** TV build: what to tell about a playback that cannot be resumed, instead of the raw English text of the player. */
@StringRes
private fun fatalPlaybackMessage(errorCode: Int): Int = when (errorCode) {
    in IO_ERRORS -> R.string.player_error_playback_interrupted
    in CONTENT_ERRORS -> R.string.player_error_unsupported_content
    else -> R.string.player_error_unspecific_exception
}

/** TV build: once no retry is left, say why, then leave the player instead of keeping a black screen. */
suspend fun retryOrLeave(errorCode: Int, retry: suspend () -> Boolean, showMessage: (Int) -> Unit, leave: () -> Unit) {
    if (retry()) return
    showMessage(fatalPlaybackMessage(errorCode))
    leave()
}

/** TV build: ce que le serveur a encore le droit de faire à une relance ; null = aucune contrainte. */
data class FallbackFlags(val directPlay: Boolean?, val directStream: Boolean?, val allowVideoStreamCopy: Boolean? = null)

/** Le décodeur matériel a refusé l'image : aucun décodeur logiciel de secours n'existe pour la vidéo. */
fun isVideoDecoderFailure(cause: Throwable?): Boolean = cause is MediaCodecVideoDecoderException

/**
 * TV build: relancer le même flux ne sert à rien quand le décodeur vidéo de la TV l'a refusé (un flux « remuxé »
 * garde la même vidéo, même sans lecture directe). Dans ce cas on interdit au serveur de recopier la vidéo : il la ré-encode.
 */
fun fallbackFlags(attempt: Int, videoDecoderFailed: Boolean): FallbackFlags =
    if (videoDecoderFailed) {
        FallbackFlags(directPlay = false, directStream = false, allowVideoStreamCopy = false)
    } else {
        FallbackFlags(directPlay = if (attempt > 1) false else null, directStream = if (attempt > 2) false else null)
    }

/**
 * TV build: un ré-encodage demandé avec le plafond de débit de l'appareil (120 Mbit/s par défaut) fait tourner le
 * serveur à vide. On ne demande jamais plus que le débit du fichier d'origine.
 */
fun reencodeBitrate(requested: Int?, sourceBitrate: Int?): Int? =
    if (requested != null && sourceBitrate != null) minOf(requested, sourceBitrate) else requested ?: sourceBitrate
