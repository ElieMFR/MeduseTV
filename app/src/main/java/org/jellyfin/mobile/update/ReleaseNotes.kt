package org.jellyfin.mobile.update

/** Ligne des notes de version, telle qu'affichée dans la fenêtre de mise à jour */
data class NoteLine(val kind: Kind, val parts: List<Part>) {
    enum class Kind { HEADING, BULLET, TEXT }

    data class Part(val text: String, val bold: Boolean)
}

private val HEADING = Regex("""^#+\s*""")
private val BULLET = Regex("""^[-*•]\s+""")
private val RULE = Regex("""^(-{3,}|\*{3,}|_{3,})$""")

/**
 * Les notes de version sont en Markdown sur Gitea. Seul ce qu'elles utilisent est compris : titres, puces et gras.
 * Le reste est affiché comme du texte.
 */
fun parseReleaseNotes(markdown: String): List<NoteLine> = markdown
    .lines()
    .map(String::trim)
    .filterNot { it.isEmpty() || RULE.matches(it) }
    .map { line ->
        val kind = when {
            HEADING.containsMatchIn(line) -> NoteLine.Kind.HEADING
            BULLET.containsMatchIn(line) -> NoteLine.Kind.BULLET
            else -> NoteLine.Kind.TEXT
        }
        NoteLine(kind, boldParts(line.replaceFirst(HEADING, "").replaceFirst(BULLET, "")))
    }

/** Découpe sur les `**` : un morceau sur deux est en gras */
private fun boldParts(text: String): List<NoteLine.Part> = text
    .replace("__", "**")
    .replace("`", "")
    // Espaces insécables : un guillemet ne reste pas seul en bout de ligne
    .replace("« ", "« ")
    .replace(" »", " »")
    .split("**")
    .mapIndexed { index, part -> NoteLine.Part(part, bold = index % 2 == 1) }
    .filter { it.text.isNotEmpty() }
