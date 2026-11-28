package org.jellyfin.mobile.update

import io.kotest.matchers.shouldBe
import org.jellyfin.mobile.update.NoteLine.Kind
import org.jellyfin.mobile.update.NoteLine.Part
import org.junit.jupiter.api.Test

class ReleaseNotesTest {
    @Test
    fun `titres, puces et gras des notes publiees`() {
        parseReleaseNotes("### Corrections\r\n\r\n- **Une correction.**\r\n- Une **autre** ligne\r\n") shouldBe listOf(
            NoteLine(Kind.HEADING, listOf(Part("Corrections", false))),
            NoteLine(Kind.BULLET, listOf(Part("Une correction.", true))),
            NoteLine(Kind.BULLET, listOf(Part("Une ", false), Part("autre", true), Part(" ligne", false))),
        )
    }

    @Test
    fun `les guillemets restent colles a leur mot`() {
        parseReleaseNotes("Atteint « Choisir » ici").single().parts.single().text shouldBe "Atteint « Choisir » ici"
    }

    @Test
    fun `texte simple, separateurs et lignes vides`() {
        parseReleaseNotes("Bonjour\n\n---\n") shouldBe listOf(NoteLine(Kind.TEXT, listOf(Part("Bonjour", false))))
        parseReleaseNotes("") shouldBe emptyList()
    }
}
