package org.jellyfin.mobile.player.interaction

import org.jellyfin.sdk.model.api.GeneralCommand
import org.jellyfin.sdk.model.api.GeneralCommandType

private const val DEFAULT_MESSAGE_MS = 8_000L
private const val MIN_MESSAGE_MS = 2_000L
private const val MAX_MESSAGE_MS = 30_000L

/** TV build: a message the server sends to this device while a video plays (`DisplayMessage`). */
data class ServerMessage(val text: String, val durationMs: Long) {
    companion object {
        /** The server command of a message, null for any other command */
        fun from(command: GeneralCommand?): ServerMessage? {
            if (command?.name != GeneralCommandType.DISPLAY_MESSAGE) return null
            val arguments = command.arguments
            return of(arguments["Header"], arguments["Text"], arguments["TimeoutMs"]?.toLongOrNull() ?: 0)
        }

        fun of(header: String?, text: String?, timeoutMs: Long): ServerMessage? {
            val lines = listOfNotNull(header, text).map(String::trim).filter(String::isNotEmpty)
            if (lines.isEmpty()) return null
            val duration = if (timeoutMs > 0) timeoutMs.coerceIn(MIN_MESSAGE_MS, MAX_MESSAGE_MS) else DEFAULT_MESSAGE_MS
            return ServerMessage(lines.joinToString("\n"), duration)
        }
    }
}
