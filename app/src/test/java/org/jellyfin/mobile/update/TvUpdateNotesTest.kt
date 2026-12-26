package org.jellyfin.mobile.update

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/** La fenêtre de mise à jour montre les notes de toutes les versions manquées, pas seulement de la dernière. */
class TvUpdateNotesTest {
    private val releases = """
        [
          {"tag_name": "1.1.0", "body": "Ancienne", "draft": false, "prerelease": false},
          {"tag_name": "1.3.0", "body": "- Trois", "draft": false, "prerelease": false},
          {"tag_name": "1.4.0", "body": "Brouillon", "draft": true, "prerelease": false},
          {"tag_name": "1.3.5", "body": "Essai", "draft": false, "prerelease": true},
          {"tag_name": "v1.2.0", "body": "- Deux\n", "draft": false, "prerelease": false}
        ]
    """

    @Test
    fun `plusieurs versions manquees, la plus recente en premier`() {
        TvUpdateChecker.missedNotes(releases, TvUpdateChecker.versionCodeOf("1.1.0")) shouldBe
            "# Version 1.3.0\n\n- Trois\n\n# Version 1.2.0\n\n- Deux"
    }

    @Test
    fun `une seule version manquee, sans titre de version`() {
        TvUpdateChecker.missedNotes(releases, TvUpdateChecker.versionCodeOf("1.2.0")) shouldBe "- Trois"
    }

    @Test
    fun `notes en deux langues, une seule est affichee`() {
        val notes = "## 🇬🇧 English\n\n### Fixes\n- One\n\n---\n\n## 🇫🇷 Français\n\n### Corrections\n- Un"
        notesForLanguage(notes, french = true) shouldBe "### Corrections\n- Un"
        notesForLanguage(notes, french = false) shouldBe "### Fixes\n- One"
        notesForLanguage("## Corrections\n- Un", french = false) shouldBe "## Corrections\n- Un"
    }
}
