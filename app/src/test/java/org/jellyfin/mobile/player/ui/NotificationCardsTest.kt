package org.jellyfin.mobile.player.ui

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.jellyfin.sdk.api.client.util.ApiSerializer
import org.junit.jupiter.api.Test

/** La liste des nouveautés du lecteur suit le panneau web de NotifySync : cartes, textes, fiche ouverte, routes. */
class NotificationCardsTest {
    private val series = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    private val season = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
    private val film = "cccccccccccccccccccccccccccccccc"

    private val words = NotificationWords(
        season = { "Saison $it" },
        episodes = { "$it épisodes" },
        tracks = { "$it pistes" },
        episodePrefix = "Ép.",
    )
    private val badgeWords = BadgeWords(
        new = "NOUVEAU",
        added = "AJOUTÉ",
        addedTo = { "AJOUTÉ À $it" },
        upgrade = "MAJ",
        kinds = mapOf("quality" to "Qualité", "codec" to "Codec", "audio" to "Audio"),
    )

    private fun episode(number: Int, seasonId: String = season, seasonNumber: Int = 2) = Notification(
        id = "e$seasonNumber$number",
        name = "Titre $number",
        category = "Series",
        type = "Episode",
        seriesName = "Ma série",
        seriesId = series,
        seasonId = seasonId,
        dateCreated = "2026-12-01T10:0$number:00Z",
        indexNumber = number,
        parentIndexNumber = seasonNumber,
    )

    private val movie = Notification(
        id = film,
        name = "Un film",
        category = "Movie",
        type = "Movie",
        dateCreated = "2026-11-01T10:00:00Z",
        productionYear = 2025,
    )

    private val twin = movie.copy(id = "col:x:$film", category = "Marvel", realItemId = film)

    @Test
    fun `des episodes d'une saison ouvrent la saison`() {
        val card = allCards(listOf(episode(1), episode(2))).single()
        card.targetId shouldBe season
        cardTitle(card) shouldBe "Ma série"
        cardSubtitle(card, words) shouldBe "Saison 2 • Ép. 1-2"
    }

    @Test
    fun `des episodes de deux saisons ouvrent la serie`() {
        val card = allCards(listOf(episode(1), episode(2, "d".repeat(32), 3))).single()
        card.targetId shouldBe series
        cardSubtitle(card, words) shouldBe "S2-S3 • 2 épisodes"
    }

    @Test
    fun `un titre seul ouvre sa fiche, celui d'une collection le titre reel`() {
        val single = allCards(listOf(episode(1))).single()
        single.targetId shouldBe "e21"
        cardTitle(single) shouldBe "S02E01 - Titre 1"
        cardSubtitle(single, words) shouldBe "Ma série"
        allCards(listOf(movie)).single().targetId shouldBe film
        allCards(listOf(twin)).single().targetId shouldBe film
    }

    @Test
    fun `onglets, doublon de collection et favoris`() {
        val items = listOf(movie.copy(isFavorite = true), twin, episode(1).copy(categoryOrder = 0))
        val all = notificationView(items, "All")
        all.filters shouldBe listOf("All", "Series", "Movie", "Marvel", FILTER_FAVORITES)
        all.cards.map { it.key } shouldBe listOf("e21", film)
        all.cards.last().alsoIn shouldBe listOf("Marvel")
        notificationView(items, "Marvel").cards.map { it.key } shouldBe listOf("col:x:$film")
        notificationView(items, "Disparu").filter shouldBe "All"
        notificationView(listOf(movie.copy(category = "Other")), "All").filters shouldBe listOf("All")
    }

    @Test
    fun `badges, le nouveau reste une fois marque lu`() {
        val card = allCards(listOf(movie.copy(isRead = true))).single()
        cardBadges(card, emptySet(), "All", badgeWords) shouldBe emptyList()
        cardBadges(card, setOf(film), "All", badgeWords).single().text shouldBe "NOUVEAU"
        val upgrade = allCards(listOf(movie.copy(isUpgrade = true, upgradeKind = "codec,audio"))).single()
        cardBadges(upgrade, emptySet(), "All", badgeWords).single() shouldBe
            CardBadge("MAJ Codec & Audio", BadgeColor.UPGRADE)
        val collection = allCards(listOf(twin)).single()
        cardBadges(collection, emptySet(), "All", badgeWords).single().text shouldBe "AJOUTÉ À Marvel"
        cardBadges(collection, emptySet(), "Marvel", badgeWords).single().text shouldBe "AJOUTÉ"
    }

    @Test
    fun `seul l'onglet affiche est marque lu, la croix de Tout retire aussi le doublon`() {
        val items = listOf(movie, twin, episode(1))
        unreadOnScreen(items, "Movie") shouldBe listOf(film)
        val card = notificationView(items, "All").cards.first { it.key == film }
        dismissedIds(items, card, "All") shouldBe listOf(film, twin.id)
        dismissedIds(items, card, "Movie") shouldBe listOf(film)
        categoryIds(items, "Series") shouldBe listOf("e21")
    }

    @Test
    fun `les routes sont celles du client web`() {
        fun paths(action: NotificationAction) = notifyRequests(action, "u").map { it.path }
        paths(NotificationAction.MarkRead(listOf("a"))) shouldBe listOf("/NotifySync/MarkRead")
        paths(NotificationAction.Dismiss(listOf("a"))) shouldBe listOf("/NotifySync/Dismiss/{userId}/{itemId}")
        paths(NotificationAction.Dismiss(listOf("a", "b"))) shouldBe listOf("/NotifySync/BulkDismiss/{userId}")
        paths(NotificationAction.ClearAll) shouldBe listOf("/NotifySync/Clear/{userId}")
        val category = notifyRequests(NotificationAction.ClearCategory(List(501) { "$it" }, "Movie"), "u")
        category.map { it.path.substringAfter("NotifySync/").substringBefore('/') } shouldBe
            listOf("BulkDismiss", "BulkDismiss", "ClearCategory")
        category.last().query shouldBe mapOf("category" to "Movie")
        notifyRequests(NotificationAction.ClearCategory(emptyList(), FILTER_FAVORITES), "u").single().query shouldBe
            mapOf("favorites" to "true")
    }

    @Test
    fun `le SDK envoie les identifiants en tableau JSON`() {
        ApiSerializer.encodeRequestBody(idsBody(listOf("a", "col:x:b"))) shouldBe """["a","col:x:b"]"""
    }

    @Test
    fun `la fiche s'ouvre sans lecture, et rien d'autre qu'un identifiant ne passe dans la page`() {
        detailsScript(film)!! shouldContain "#!/details?id=$film"
        detailsScript("x';alert(1);'") shouldBe null
    }
}
