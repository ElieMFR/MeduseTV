package org.jellyfin.mobile.player.queue

import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.liveTvApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import java.util.UUID

/** TV build: ce dont on change avec « précédent » et « suivant », en plus des épisodes. */
enum class ZapKind { LIVE, REPLAY }

/** Une chaîne en direct, ou une vidéo d'une chaîne (replay XFusion). Les épisodes ont leur propre file. */
fun BaseItemDto.zapKind(): ZapKind? = when {
    type == BaseItemKind.TV_CHANNEL -> ZapKind.LIVE
    type == BaseItemKind.VIDEO && channelId != null -> ZapKind.REPLAY
    else -> null
}

/** Les chaînes dans l'ordre de leur numéro, avec le programme en cours. */
suspend fun ApiClient.liveChannels(): List<BaseItemDto> =
    liveTvApi.getLiveTvChannels(addCurrentProgram = true).content.items
        .sortedWith(compareBy({ it.channelNumber?.toDoubleOrNull() ?: Double.MAX_VALUE }, { it.name }))

/**
 * Les programmes du jour de [itemId]. Quand il est le premier ou le dernier de son jour, ceux du
 * jour voisin sont ajoutés : « précédent » et « suivant » passent d'un jour à l'autre.
 */
suspend fun ApiClient.replayPrograms(itemId: UUID): List<BaseItemDto> {
    // Le dossier du jour, puis celui de la chaîne
    val folders = libraryApi.getAncestors(itemId).content
    val day = folders.firstOrNull() ?: return emptyList()
    val programs = programsOf(day.id)
    val index = programs.indexOfFirst { it.id == itemId }
    val channel = folders.getOrNull(1)
    if (channel == null || (index > 0 && index < programs.lastIndex)) return programs

    val days = itemsApi.getItems(parentId = channel.id).content.items.sortedBy { it.premiereDate }
    val position = days.indexOfFirst { it.id == day.id }
    if (position < 0) return programs
    val before = if (index == 0) days.getOrNull(position - 1) else null
    val after = if (index == programs.lastIndex) days.getOrNull(position + 1) else null
    return before?.let { programsOf(it.id) }.orEmpty() + programs + after?.let { programsOf(it.id) }.orEmpty()
}

private suspend fun ApiClient.programsOf(folderId: UUID): List<BaseItemDto> =
    itemsApi.getItems(parentId = folderId).content.items
        .filter { it.type == BaseItemKind.VIDEO }
        .sortedBy { it.premiereDate }
