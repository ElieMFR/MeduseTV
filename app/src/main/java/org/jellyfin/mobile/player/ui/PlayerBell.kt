package org.jellyfin.mobile.player.ui

import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jellyfin.mobile.R
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.userApi
import timber.log.Timber
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private const val REFRESH_INTERVAL_MS = 5 * 60_000L
private const val BATCH_GAP_MS = 60 * 60_000L
private const val MAX_SHOWN_COUNT = 9
private const val COLLECTION_PREFIX = "col:"

/** Une entrée de « /NotifySync/Data », réduite à ce qui sert au compte. */
@Serializable
private data class Notification(
    @SerialName("Id") val id: String,
    @SerialName("Category") val category: String = "",
    @SerialName("Type") val type: String = "",
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("DateCreated") val dateCreated: String,
    @SerialName("IsRead") val isRead: Boolean = false,
    @SerialName("IsUpgrade") val isUpgrade: Boolean = false,
    @SerialName("UpgradeKind") val upgradeKind: String? = null,
    @SerialName("CardQuota") val cardQuota: Int? = null,
    @SerialName("RealItemId") val realItemId: String? = null,
) {
    val createdMs: Long
        get() {
            val format = DateTimeFormatter.ISO_DATE_TIME
            return when (val date = format.parseBest(dateCreated, OffsetDateTime::from, LocalDateTime::from)) {
                is OffsetDateTime -> date.toInstant()
                else -> (date as LocalDateTime).toInstant(ZoneOffset.UTC)
            }.toEpochMilli()
        }
}

private val json = Json { ignoreUnknownKeys = true }

/**
 * Nombre affiché sur la cloche, calculé comme le client web de NotifySync (client.js) : des cartes,
 * pas des titres. Les épisodes d'une série arrivés ensemble n'en font qu'une, chaque catégorie est
 * limitée à son quota, et le doublon d'une collection ne compte pas.
 */
fun unseenCount(data: String): Int {
    val items = json.decodeFromString<List<Notification>>(data)
    val cards = capPerCategory(groupIntoCards(items))
    return withoutCollectionTwins(cards, items).count { card -> card.any { !it.isRead } }
}

/** Texte à côté de la cloche : vide sans nouveauté, null quand la cloche ne doit pas s'afficher (plugin absent). */
fun bellText(count: Int?): String? = when {
    count == null -> null
    count <= 0 -> ""
    count > MAX_SHOWN_COUNT -> "$MAX_SHOWN_COUNT+"
    else -> count.toString()
}

private fun groupIntoCards(items: List<Notification>): List<List<Notification>> {
    val (episodes, single) = items.partition {
        (it.type == "Episode" || it.type == "Audio") && !it.seriesId.isNullOrEmpty()
    }
    val grouped = episodes
        .groupBy { it.category to it.seriesId }
        .values
        .flatMap { series ->
            series
                .sortedByDescending { it.createdMs }
                .groupBy { if (it.isUpgrade) it.upgradeKind.orEmpty() else null }
                .values
                .flatMap(::splitByArrival)
        }
    return (single.map(::listOf) + grouped).sortedByDescending { it.first().createdMs }
}

/** Un écart de plus d'une heure entre deux arrivées commence une nouvelle carte. */
private fun splitByArrival(newestFirst: List<Notification>): List<List<Notification>> {
    val batches = mutableListOf<MutableList<Notification>>()
    for (item in newestFirst) {
        val batch = batches.lastOrNull()?.takeIf { it.last().createdMs - item.createdMs <= BATCH_GAP_MS }
        if (batch == null) batches.add(mutableListOf(item)) else batch.add(item)
    }
    return batches
}

private fun capPerCategory(cards: List<List<Notification>>): List<List<Notification>> {
    val quota = cards.firstOrNull()?.first()?.cardQuota?.takeIf { it > 0 } ?: return cards
    val shown = mutableMapOf<String, Int>()
    return cards.filter { card ->
        val position = shown.merge(card.first().category, 1, Int::plus) ?: 1
        position <= quota
    }
}

private fun withoutCollectionTwins(
    cards: List<List<Notification>>,
    items: List<Notification>,
): List<List<Notification>> {
    fun normalize(id: String) = id.replace("-", "").lowercase()
    fun isCollection(card: List<Notification>) = card.any { it.id.startsWith(COLLECTION_PREFIX) }

    val realIds = items
        .filter { it.id.startsWith(COLLECTION_PREFIX) && !it.realItemId.isNullOrEmpty() }
        .associate { it.id to normalize(it.realItemId.orEmpty()) }
    val inLibraryCards = cards.filterNot(::isCollection).flatten().map { normalize(it.id) }.toSet()
    return cards.filterNot { card -> isCollection(card) && card.all { realIds[it.id] in inLibraryCards } }
}

/** Nouveautés non vues de l'utilisateur connecté, null sans le plugin ou en cas d'erreur. Ne marque rien comme vu. */
suspend fun ApiClient.unseenNotifications(): Int? = try {
    withContext(Dispatchers.IO) {
        val userId = userApi.getCurrentUser().content.id
        val response = request(pathTemplate = "/NotifySync/Data", queryParameters = mapOf("userId" to userId))
        unseenCount(response.body.decodeToString())
    }
} catch (e: ApiClientException) {
    Timber.d(e, "NotifySync notifications unavailable")
    null
} catch (e: IllegalArgumentException) {
    // SerializationException : réponse qui n'est pas la liste attendue
    Timber.w(e, "Unreadable NotifySync notifications")
    null
} catch (e: DateTimeException) {
    Timber.w(e, "Unreadable NotifySync notification date")
    null
}

/** TV build: cloche à côté du titre, affichée avec lui, jamais sélectionnable. */
class PlayerBell(
    private val view: View,
    private val badge: TextView,
    private val scope: CoroutineScope,
    private val load: suspend () -> Int?,
) {
    private var lastRequestMs: Long? = null

    /** À appeler quand le titre apparaît : le serveur n'est redemandé que toutes les 5 minutes. */
    fun refresh(elapsedMs: Long) {
        if (lastRequestMs?.let { elapsedMs - it < REFRESH_INTERVAL_MS } == true) return
        lastRequestMs = elapsedMs
        scope.launch { show(load()) }
    }

    private fun show(count: Int?) {
        val text = bellText(count)
        view.isVisible = text != null
        if (count == null || text == null) return
        badge.text = text
        badge.isVisible = text.isNotEmpty()
        view.contentDescription = view.resources.getQuantityString(R.plurals.player_bell_description, count, count)
    }
}
