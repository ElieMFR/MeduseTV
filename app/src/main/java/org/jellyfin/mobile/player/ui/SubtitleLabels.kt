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
    // Mandarin : code courant dans les fichiers, sans nom pour Java
    "cmn" to "zh",
)

private val TERMINOLOGY_CODES: Map<String, String> by lazy {
    Locale.getISOLanguages().associateBy { Locale.forLanguageTag(it).isO3Language }
}

private val FORCED_TITLE = Regex("""(?i)\bforc""")
private val HEARING_IMPAIRED_TITLE = Regex("""(?i)\b(sdh|cc|malentendant|hearing)""")

private fun languageName(code: String?, locale: Locale): String? {
    val lower = code?.lowercase(Locale.ROOT)?.takeUnless { it.isBlank() || it == "und" } ?: return null
    val short = BIBLIOGRAPHIC_CODES[lower] ?: TERMINOLOGY_CODES[lower] ?: lower
    val name = Locale.forLanguageTag(short).getDisplayLanguage(locale).takeUnless { it.isBlank() }
    return name?.replaceFirstChar { it.titlecase(locale) }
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
 * Noms en clair des pistes de sous-titres, par numéro de piste : « Français (forcés) ».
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

/** Mots ajoutés au nom d'une piste son. */
data class AudioWords(val default: String, val stereo: String, val unknown: String)

private val CODEC_NAMES = mapOf(
    "ac3" to "Dolby Digital",
    "eac3" to "Dolby Digital+",
    "truehd" to "Dolby TrueHD",
    "opus" to "Opus",
    "vorbis" to "Vorbis",
)

private fun audioLabel(stream: MediaStream, words: AudioWords, locale: Locale, withCodec: Boolean): String {
    val name = languageName(stream.language, locale) ?: stream.title?.trim()?.ifEmpty { null } ?: words.unknown
    val codec = stream.codec?.takeIf { withCodec }?.lowercase(Locale.ROOT)?.let { CODEC_NAMES[it] ?: it.uppercase(Locale.ROOT) }
    val channels = stream.channelLayout?.let { if (it.equals("stereo", ignoreCase = true)) words.stereo else it }
    val label = listOfNotNull(name, codec, channels).joinToString(" · ")
    return if (stream.isDefault) "$label (${words.default})" else label
}

/**
 * Noms des pistes son dans la langue de la TV : « Français · stéréo (par défaut) ».
 * Le format (DTS, AAC…) n'est ajouté que s'il est demandé ou s'il départage deux pistes.
 */
fun audioLabels(
    streams: List<MediaStream>,
    words: AudioWords,
    locale: Locale,
    withCodec: Boolean = false,
): Map<Int, String> {
    val short = streams.associate { it.index to audioLabel(it, words, locale, withCodec) }
    val twins = short.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    val plain = streams.associate { stream ->
        val label = short.getValue(stream.index)
        stream.index to if (label in twins) audioLabel(stream, words, locale, withCodec = true) else label
    }
    val shared = plain.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    val seen = mutableMapOf<String, Int>()
    return streams.associate { stream ->
        val label = plain.getValue(stream.index)
        val title = stream.title?.trim()?.ifEmpty { null }
        val full = if (label in shared && title != null) "$label · $title" else label
        val count = seen.merge(full, 1, Int::plus) ?: 1
        stream.index to if (count > 1) "$full $count" else full
    }
}
