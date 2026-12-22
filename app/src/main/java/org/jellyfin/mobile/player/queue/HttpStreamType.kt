package org.jellyfin.mobile.player.queue

import androidx.media3.common.MimeTypes
import org.jellyfin.sdk.model.api.MediaProtocol
import org.jellyfin.sdk.model.api.MediaSourceInfo

/** Fichiers vidéo entiers : le lecteur les reconnaît seul, contrairement à ce qu'on lui annoncerait à tort. */
private val FILE_FORMATS = setOf("mp4", "m4v", "mov", "mkv", "matroska", "webm", "avi")

/**
 * Type à annoncer au lecteur pour une vidéo donnée par une adresse web, vide pour le laisser le trouver seul.
 * TV build: seuls les fichiers reconnus (films et séries XFusion) changent, le reste reste annoncé comme du HLS.
 */
internal fun httpStreamMimeType(container: String?, url: String): String? {
    val path = url.substringBefore('?').substringBefore('#').lowercase()
    val formats = container.orEmpty().lowercase().split(',')
    val isPlainFile = !path.endsWith(".m3u8") &&
        (formats.any { it in FILE_FORMATS } || path.substringAfterLast('.') in FILE_FORMATS)
    return if (isPlainFile) null else MimeTypes.APPLICATION_M3U8
}

/**
 * Vrai pour un fichier donné par une adresse web dont le débit dépasse la limite choisie, ou n'est pas connu :
 * le serveur ignore la limite tant qu'il est lu tel quel.
 */
internal fun isWebFileOverLimit(source: MediaSourceInfo, limit: Int?): Boolean =
    limit != null && source.protocol == MediaProtocol.HTTP && !source.isInfiniteStream &&
        (source.bitrate ?: Int.MAX_VALUE) > limit &&
        httpStreamMimeType(source.container, source.path.orEmpty()) == null
