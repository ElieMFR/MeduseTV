@file:Suppress("TooManyFunctions")

package org.jellyfin.mobile.player.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

// TV build: les cartes de la cloche NotifySync, calculées comme le client web du plugin (client.js).

private const val BATCH_GAP_MS = 60 * 60_000L
private const val COLLECTION_PREFIX = "col:"
private const val MAX_SPAN = 50
private const val MAX_NAMED_COLLECTIONS = 2
private const val WEEK_DAYS = 6L

internal const val FILTER_ALL = "All"
internal const val FILTER_FAVORITES = "__fav"
private const val OTHER_CATEGORY = "Other"

/** Une entrée de « /NotifySync/Data ». */
@Serializable
internal data class Notification(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = "",
    @SerialName("Category") val category: String = "",
    @SerialName("Type") val type: String = "",
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("SeasonId") val seasonId: String? = null,
    @SerialName("DateCreated") val dateCreated: String,
    @SerialName("ProductionYear") val productionYear: Int? = null,
    @SerialName("BackdropImageTags") val backdropTags: List<String>? = null,
    @SerialName("PrimaryImageTag") val primaryTag: String? = null,
    @SerialName("IndexNumber") val indexNumber: Int? = null,
    @SerialName("IndexNumberEnd") val indexNumberEnd: Int? = null,
    @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerialName("IsRead") val isRead: Boolean = false,
    @SerialName("IsFavorite") val isFavorite: Boolean = false,
    @SerialName("IsUpgrade") val isUpgrade: Boolean = false,
    @SerialName("UpgradeKind") val upgradeKind: String? = null,
    @SerialName("UpgradeDetail") val upgradeDetail: String? = null,
    @SerialName("CategoryOrder") val categoryOrder: Int? = null,
    @SerialName("CardQuota") val cardQuota: Int? = null,
    @SerialName("RealItemId") val realItemId: String? = null,
) {
    val createdMs: Long by lazy {
        val format = DateTimeFormatter.ISO_DATE_TIME
        when (val date = format.parseBest(dateCreated, OffsetDateTime::from, LocalDateTime::from)) {
            is OffsetDateTime -> date.toInstant()
            else -> (date as LocalDateTime).toInstant(ZoneOffset.UTC)
        }.toEpochMilli()
    }
}

/** Une carte : un titre, ou les épisodes d'une série arrivés ensemble ([items], du plus récent au plus ancien). */
internal data class NotificationCard(
    val items: List<Notification>,
    val alsoIn: List<String> = emptyList(),
) {
    val latest: Notification get() = items.first()
    val isGroup: Boolean get() = items.size > 1
    val memberIds: List<String> get() = items.map { it.id }

    /** Ce qui reconnaît la carte d'un dessin à l'autre. */
    val key: String get() = latest.id
    val isCollection: Boolean get() = items.any { it.id.startsWith(COLLECTION_PREFIX) }
    val isFavorite: Boolean get() = items.any { it.isFavorite }
    val isUnread: Boolean get() = items.any { !it.isRead }

    /** La fiche qu'ouvre un clic sur la carte web (« NavId », sinon le titre réel). */
    val targetId: String
        get() = when {
            !isGroup -> latest.realItemId?.takeIf(String::isNotEmpty) ?: latest.id
            latest.seasonId != null && items.all { it.seasonId == latest.seasonId } -> latest.seasonId.orEmpty()
            else -> latest.seriesId.orEmpty()
        }

    /** Identifiant des images : la série d'un groupe, sinon le titre réel. */
    val imageId: String
        get() = if (isGroup) latest.seriesId.orEmpty() else latest.realItemId?.takeIf(String::isNotEmpty) ?: latest.id
}

private val json = Json { ignoreUnknownKeys = true }

internal fun parseNotifications(data: String): List<Notification> = json.decodeFromString(data)

/** Toutes les cartes, avant le quota : ce sur quoi travaillent Favoris et le retrait. */
internal fun allCards(items: List<Notification>): List<NotificationCard> {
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
    return (single.map(::listOf) + grouped)
        .sortedByDescending { it.first().createdMs }
        .map { NotificationCard(it) }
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

private fun capPerCategory(cards: List<NotificationCard>): List<NotificationCard> {
    val quota = cards.firstOrNull()?.latest?.cardQuota?.takeIf { it > 0 } ?: return cards
    val shown = mutableMapOf<String, Int>()
    return cards.filter { card ->
        val position = shown.merge(card.latest.category, 1, Int::plus) ?: 1
        position <= quota
    }
}

private fun normalizeId(id: String) = id.replace("-", "").lowercase()

/** Dans « Tout », un titre aussi annoncé par une collection ne fait qu'une carte, qui nomme la collection. */
private fun mergeCollectionTwins(cards: List<NotificationCard>, items: List<Notification>): List<NotificationCard> {
    val collectionOf = items
        .filter { it.id.startsWith(COLLECTION_PREFIX) && !it.realItemId.isNullOrEmpty() }
        .associate { it.id to (normalizeId(it.realItemId.orEmpty()) to it.category) }
    if (collectionOf.isEmpty()) return cards
    val libraryCardOf = cards.filterNot { it.isCollection }
        .flatMap { card -> card.memberIds.map { normalizeId(it) to card.key } }
        .toMap()
    val alsoIn = mutableMapOf<String, MutableSet<String>>()
    val kept = cards.filter { card ->
        val twins = card.memberIds.map { collectionOf[it] }
        val duplicate = card.isCollection && twins.all { it != null && it.first in libraryCardOf }
        if (duplicate) {
            twins.filterNotNull().forEach { (real, name) ->
                alsoIn.getOrPut(libraryCardOf.getValue(real)) { linkedSetOf() }.add(name)
            }
        }
        !duplicate
    }
    return kept.map { card -> alsoIn[card.key]?.let { card.copy(alsoIn = it.toList()) } ?: card }
}

/** Nombre affiché sur la cloche : des cartes, pas des titres. */
internal fun unseenCount(items: List<Notification>): Int =
    mergeCollectionTwins(capPerCategory(allCards(items)), items).count { it.isUnread }

internal fun unseenCount(data: String): Int = unseenCount(parseNotifications(data))

/** Ce que montre le panneau : les onglets (vide ou « Tout » d'abord), l'onglet choisi et ses cartes. */
internal data class NotificationView(
    val filter: String,
    val filters: List<String>,
    val cards: List<NotificationCard>,
)

internal fun notificationView(items: List<Notification>, wanted: String): NotificationView {
    val all = allCards(items)
    val grouped = capPerCategory(all)
    // Les catégories dans l'ordre réglé sur le serveur, puis les autres, la plus récente d'abord
    val categories = grouped
        .distinctBy { it.latest.category }
        .sortedBy { it.latest.categoryOrder ?: Int.MAX_VALUE }
        .map { it.latest.category }
        .filter { it != FILTER_ALL }
    val showCategories = categories.size > 1 || categories.size == 1 && categories.first() != OTHER_CATEGORY
    val favorites = all.filter { it.isFavorite }
    val filters = buildList {
        add(FILTER_ALL)
        if (showCategories) addAll(categories)
        if (favorites.isNotEmpty()) add(FILTER_FAVORITES)
    }
    // Un onglet vidé disparaît : retour à « Tout »
    val filter = wanted.takeIf { it == FILTER_FAVORITES && it in filters || it in categories } ?: FILTER_ALL
    val cards = when (filter) {
        FILTER_ALL -> mergeCollectionTwins(grouped, items)
        FILTER_FAVORITES -> capPerCategory(favorites)
        else -> grouped.filter { it.latest.category == filter }
    }
    return NotificationView(filter, filters, cards)
}

/** Les titres non lus de l'onglet affiché : le web les marque lus à l'ouverture et au changement d'onglet. */
internal fun unreadOnScreen(items: List<Notification>, filter: String): List<String> {
    val favorites = if (filter == FILTER_FAVORITES) {
        allCards(items).filter { it.isFavorite }.flatMap { it.memberIds }.toSet()
    } else {
        emptySet()
    }
    return items
        .filter { !it.isRead }
        .filter {
            when (filter) {
                FILTER_ALL -> true
                FILTER_FAVORITES -> it.id in favorites
                else -> it.category == filter
            }
        }
        .map { it.id }
}

/** Ce que retire la croix d'une carte : ses titres, et dans « Tout » leurs doublons de collection. */
internal fun dismissedIds(items: List<Notification>, card: NotificationCard, filter: String): List<String> {
    if (filter != FILTER_ALL || card.isCollection) return card.memberIds
    val wanted = card.memberIds.map(::normalizeId).toSet()
    val twins = items
        .filter { it.id.startsWith(COLLECTION_PREFIX) && normalizeId(it.realItemId.orEmpty()) in wanted }
        .map { it.id }
    return card.memberIds + twins
}

/** Tous les titres d'un onglet, y compris ceux que le quota cache. */
internal fun categoryIds(items: List<Notification>, filter: String): List<String> = allCards(items)
    .filter { if (filter == FILTER_FAVORITES) it.isFavorite else it.latest.category == filter }
    .flatMap { it.memberIds }

/** Les mots des sous-titres, fournis par les ressources. */
internal class NotificationWords(
    val season: (Int) -> String,
    val episodes: (Int) -> String,
    val tracks: (Int) -> String,
    val episodePrefix: String,
)

/** « 1-3, 5 » */
private fun runs(numbers: List<Int>, label: (Int) -> String): String {
    val runs = mutableListOf<MutableList<Int>>()
    numbers.distinct().sorted().forEach { number ->
        val run = runs.lastOrNull()?.takeIf { it.last() + 1 == number }
        if (run == null) runs.add(mutableListOf(number)) else run.add(number)
    }
    return runs.joinToString(", ") { run ->
        if (run.size == 1) label(run.first()) else "${label(run.first())}-${label(run.last())}"
    }
}

private fun episodeSpan(item: Notification): List<Int> {
    val first = item.indexNumber ?: return emptyList()
    val last = item.indexNumberEnd ?: return listOf(first)
    return if (last <= first || last - first > MAX_SPAN) listOf(first) else (first..last).toList()
}

private fun groupSubtitle(card: NotificationCard, words: NotificationWords): String {
    val numbers = card.items.map(::episodeSpan)
    val count = numbers.sumOf { it.size.coerceAtLeast(1) }
    if (card.latest.type == "Audio") return words.tracks(count)
    val allSeasons = card.items.map { it.parentIndexNumber }
    val seasons = allSeasons.filterNotNull().filter { it > 0 }.distinct()
    val episodes = numbers.flatten().filter { it > 0 }
    // Un épisode spécial (saison 0) se numérote à part : une suite mélangerait les deux
    val detail = if (seasons.size == 1 && 0 !in allSeasons && episodes.isNotEmpty()) {
        "${words.episodePrefix} ${runs(episodes) { it.toString() }}"
    } else {
        words.episodes(count)
    }
    val label = when (seasons.size) {
        0 -> return detail
        1 -> words.season(seasons.first())
        else -> runs(seasons) { "S$it" }
    }
    return "$label • $detail"
}

private fun episodeTitle(item: Notification): String {
    fun twoDigits(number: Int) = number.toString().padStart(2, '0')
    val season = item.parentIndexNumber?.takeIf { it > 0 }?.let { "S${twoDigits(it)}" }.orEmpty()
    val end = item.indexNumberEnd
        ?.takeIf { it > (item.indexNumber ?: it) }
        ?.let { "-E${twoDigits(it)}" }
        .orEmpty()
    val episode = item.indexNumber?.takeIf { it > 0 }?.let { "E${twoDigits(it)}$end" }.orEmpty()
    val code = season + episode
    return if (code.isEmpty() || code in item.name) item.name else "$code - ${item.name}"
}

internal fun cardTitle(card: NotificationCard): String = with(card.latest) {
    when {
        card.isGroup -> seriesName?.takeIf(String::isNotEmpty) ?: name
        type == "Episode" -> episodeTitle(this)
        else -> name
    }
}

internal fun cardSubtitle(card: NotificationCard, words: NotificationWords): String {
    val item = card.latest
    val sub = when {
        card.isGroup -> groupSubtitle(card, words)
        item.type == "Episode" -> item.seriesName.orEmpty()
        item.type == "Audio" && !item.seriesName.isNullOrEmpty() -> item.seriesName
        else -> item.productionYear?.toString().orEmpty()
    }
    val detail = item.upgradeDetail
        ?.takeIf { item.isUpgrade && card.items.all { member -> member.upgradeDetail == it } }
        ?: return sub
    return if (sub.isEmpty()) detail else "$sub • $detail"
}

internal enum class BadgeColor { NEW, UPGRADE, COLLECTION }

internal data class CardBadge(val text: String, val color: BadgeColor)

internal class BadgeWords(
    val new: String,
    val added: String,
    val addedTo: (String) -> String,
    val upgrade: String,
    /** Qualité, codec, audio : la clé du plugin et son mot. */
    val kinds: Map<String, String>,
)

private fun upgradeText(item: Notification, words: BadgeWords): String {
    val kinds = item.upgradeKind.orEmpty().split(',').mapNotNull { words.kinds[it.trim()] }
    // Les trois à la fois : « MAJ » seul
    val suffix = if (kinds.size in 1..2) kinds.joinToString(" & ") else ""
    return if (suffix.isEmpty()) words.upgrade else "${words.upgrade} $suffix"
}

/** [seen] : les titres marqués lus pendant que le panneau est ouvert, leur « NOUVEAU » reste à l'écran. */
internal fun cardBadges(
    card: NotificationCard,
    seen: Set<String>,
    filter: String,
    words: BadgeWords,
): List<CardBadge> {
    val item = card.latest
    val own = when {
        item.isUpgrade -> CardBadge(upgradeText(item, words), BadgeColor.UPGRADE)
        card.isCollection -> {
            val text = if (filter == item.category) words.added else words.addedTo(item.category)
            CardBadge(text, BadgeColor.COLLECTION)
        }
        card.isUnread || card.memberIds.any { it in seen } -> CardBadge(words.new, BadgeColor.NEW)
        else -> null
    }
    val named = card.alsoIn.take(MAX_NAMED_COLLECTIONS).map { words.addedTo(it) }
    val rest = (card.alsoIn.size - MAX_NAMED_COLLECTIONS).takeIf { it > 0 }?.let { listOf("+$it") }.orEmpty()
    return listOfNotNull(own) + (named + rest).map { CardBadge(it, BadgeColor.COLLECTION) }
}

internal enum class NotificationSection { TODAY, WEEK, OLDER }

private fun dayOf(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

internal fun sectionOf(createdMs: Long, nowMs: Long, zone: ZoneId): NotificationSection {
    val today = dayOf(nowMs, zone)
    val day = dayOf(createdMs, zone)
    return when {
        day >= today -> NotificationSection.TODAY
        day >= today.minusDays(WEEK_DAYS) -> NotificationSection.WEEK
        else -> NotificationSection.OLDER
    }
}

/** L'heure pour aujourd'hui ([time]), le jour pour la semaine, la date avant. */
internal fun shortWhen(createdMs: Long, nowMs: Long, zone: ZoneId, locale: Locale, time: (Long) -> String): String {
    val date = dayOf(createdMs, zone)
    return when (sectionOf(createdMs, nowMs, zone)) {
        NotificationSection.TODAY -> time(createdMs)
        NotificationSection.WEEK -> date.dayOfWeek.shortName(locale)
        NotificationSection.OLDER -> {
            val pattern = if (date.year == dayOf(nowMs, zone).year) "d MMM" else "d MMM yyyy"
            DateTimeFormatter.ofPattern(pattern, locale).format(date)
        }
    }
}

private fun DayOfWeek.shortName(locale: Locale) = getDisplayName(java.time.format.TextStyle.SHORT, locale)

/** Chemin d'une image, à la suite de l'adresse du serveur. */
internal fun imagePath(itemId: String, type: String, width: Int, height: Int, tag: String? = null): String =
    "/Items/$itemId/Images/$type?fillWidth=$width&fillHeight=$height&quality=80" +
        tag?.takeIf(String::isNotEmpty)?.let { "&tag=$it" }.orEmpty()

private val ITEM_ID = Regex("[0-9a-fA-F-]{32,36}")

/** La navigation d'un clic sur la carte web vers la fiche, sans lecture. Null si l'identifiant n'en est pas un. */
internal fun detailsScript(itemId: String): String? {
    if (!ITEM_ID.matches(itemId)) return null
    return "(function(){var c=window.ApiClient,s=c&&c.serverId?c.serverId():''," +
        "d='#!/details?id=$itemId'+(s?'&serverId='+s:'');" +
        "if(window.Emby&&window.Emby.Page&&window.Emby.Page.show){window.Emby.Page.show(d)}" +
        "else{window.location.hash=d}})();"
}
