@file:Suppress("MatchingDeclarationName")

package org.jellyfin.mobile.player.ui

import org.jellyfin.sdk.model.api.MediaStream
import java.util.Locale

/** Mots ajoutés au nom de la langue d'une piste de sous-titres. */
data class SubtitleWords(val forced: String, val hearingImpaired: String, val unknown: String)

/** Codes bibliographiques à trois lettres, que Java ne connaît pas. */
private val BIBLIOGRAPHIC_CODES = mapOf(
    "alb" to "sq", "arm" to "hy", "baq" to "eu", "bur" to "my", "chi" to "zh", "cze" to "cs",
    "dut" to "nl", "fre" to "fr", "geo" to "ka", "ger" to "de", "gre" to "el", "ice" to "is",
    "mac" to "mk", "mao" to "mi", "may" to "ms", "per" to "fa", "rum" to "ro", "slo" to "sk",
    "tib" to "bo", "wel" to "cy",
)

private val TERMINOLOGY_CODES: Map<String, String> by lazy {
    Locale.getISOLanguages().associateBy { Locale.forLanguageTag(it).isO3Language }
}

private val FORCED_TITLE = Regex("""(?i)\bforc""")
private val HEARING_IMPAIRED_TITLE = Regex("""(?i)\b(sdh|cc|malentendant|hearing)""")

private fun languageName(code: String?, locale: Locale): String? {
    val lower = code?.lowercase(Locale.ROOT)?.takeUnless { it.isBlank() || it == "und" } ?: return null
    val short = BIBLIOGRAPHIC_CODES[lower] ?: TERMINOLOGY_CODES[lower] ?: lower
    return Locale.forLanguageTag(short).getDisplayLanguage(locale).takeUnless { it.isBlank() }
}

private fun subtitleLabel(stream: MediaStream, words: SubtitleWords, locale: Locale): String {
    val title = stream.title?.trim().orEmpty()
    val name = languageName(stream.language, locale) ?: title.ifEmpty { words.unknown }
    val details = listOfNotNull(
        words.forced.takeIf { stream.isForced || FORCED_TITLE.containsMatchIn(title) },
        words.hearingImpaired.takeIf { stream.isHearingImpaired || HEARING_IMPAIRED_TITLE.containsMatchIn(title) },
    )
    return if (details.isEmpty()) name else "$name (${details.joinToString(", ")})"
}

/**
 * Noms en clair des pistes de sous-titres, par numéro de piste : « français (forcés) ».
 * Deux pistes qui auraient le même nom gardent leur titre, ou à défaut un numéro.
 */
fun subtitleLabels(streams: List<MediaStream>, words: SubtitleWords, locale: Locale): Map<Int, String> {
    val plain = streams.associate { it.index to subtitleLabel(it, words, locale) }
    val sharedNames = plain.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    val titled = streams.associate { stream ->
        val label = plain.getValue(stream.index)
        val title = stream.title?.trim()?.takeUnless { it.isEmpty() || it.equals(label, ignoreCase = true) }
        stream.index to if (label in sharedNames && title != null) "$label · $title" else label
    }
    val seen = mutableMapOf<String, Int>()
    return streams.associate { stream ->
        val label = titled.getValue(stream.index)
        val count = seen.merge(label, 1, Int::plus) ?: 1
        stream.index to if (count > 1) "$label $count" else label
    }
}
