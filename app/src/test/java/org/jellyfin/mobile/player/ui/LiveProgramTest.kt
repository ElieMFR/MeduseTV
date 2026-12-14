package org.jellyfin.mobile.player.ui

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.sdk.model.DateTime
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.junit.jupiter.api.Test
import java.io.File

/** D23 : sur une chaîne en direct, « EN DIRECT » et l'émission en cours. Rien de tout cela en replay. */
class LiveProgramTest {
    private val start = DateTime.of(2026, 12, 13, 13, 45)
    private val end = DateTime.of(2026, 12, 13, 14, 40)
    private val format = { time: DateTime -> "%02d:%02d".format(time.hour, time.minute) }

    private fun program(name: String = "Un jour, un doc week-end") = mockk<BaseItemDto> {
        every { this@mockk.name } returns name
        every { startDate } returns start
        every { endDate } returns end
    }

    private fun item(kind: BaseItemKind) = mockk<BaseItemDto> { every { type } returns kind }

    @Test
    fun `seule une chaine en direct est concernee, pas un replay ni un film`() {
        isLiveChannel(item(BaseItemKind.TV_CHANNEL)) shouldBe true
        isLiveChannel(item(BaseItemKind.VIDEO)) shouldBe false
        isLiveChannel(item(BaseItemKind.MOVIE)) shouldBe false
        isLiveChannel(null) shouldBe false
    }

    @Test
    fun `nom et horaires de l'emission`() {
        val live = LiveProgram().apply { reset(program()) }
        live.line(start.plusMinutes(5), format) shouldBe "Un jour, un doc week-end  ·  13:45 – 14:40"
    }

    @Test
    fun `chaine sans guide, rien a la place de l'heure de fin`() {
        LiveProgram().line(start, format) shouldBe ""
    }

    @Test
    fun `une emission finie disparait et se redemande au plus toutes les 30 secondes`() {
        val live = LiveProgram().apply { reset(program()) }
        live.shouldRefresh(start.plusMinutes(5), 1_000) shouldBe false
        live.line(end, format) shouldBe ""
        live.shouldRefresh(end, 10_000) shouldBe true
        live.shouldRefresh(end, 20_000) shouldBe false
        live.shouldRefresh(end, 41_000) shouldBe true
    }

    @Test
    fun `le badge est a cote du titre et masque par defaut`() {
        val layout = File("src/main/res/layout/exo_player_control_view.xml").readText()
        val toolbar = layout.substringAfter("<androidx.appcompat.widget.Toolbar")
            .substringBefore("</androidx.appcompat.widget.Toolbar>")
        toolbar shouldContain "@+id/live_badge"
        toolbar.substringAfter("@+id/live_badge").substringBefore("/>") shouldContain "android:visibility=\"gone\""
    }
}
