package org.jellyfin.mobile.player

import androidx.annotation.StringRes
import org.jellyfin.mobile.R

sealed class PlayerException(
    cause: Throwable?,
    @StringRes val messageRes: Int,
) : Exception(cause) {
    class InvalidPlayOptions(
        cause: Throwable? = null,
    ) : PlayerException(cause, R.string.player_error_invalid_play_options)
    class NetworkFailure(
        cause: Throwable? = null,
    ) : PlayerException(cause, R.string.player_error_network_failure)
    class UnsupportedContent(
        cause: Throwable? = null,
    ) : PlayerException(cause, R.string.player_error_unsupported_content)
}
