package org.jellyfin.mobile.player

import androidx.annotation.StringRes
import androidx.media3.common.PlaybackException
import org.jellyfin.mobile.R

private val IO_ERRORS =
    PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
private val CONTENT_ERRORS =
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED until PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED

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
