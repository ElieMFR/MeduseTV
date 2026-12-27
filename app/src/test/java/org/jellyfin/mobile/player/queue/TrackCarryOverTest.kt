package org.jellyfin.mobile.player.queue

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.junit.jupiter.api.Test

// Relevé sur la Freebox le 2026-12-12 : sous-titres français choisis, l'épisode suivant revenait en anglais
class TrackCarryOverTest {
    private fun stream(position: Int, lang: String, forced: Boolean = false) = mockk<MediaStream> {
        every { index } returns position
        every { language } returns lang
        every { title } returns null
        every { codec } returns "subrip"
        every { isForced } returns forced
    }

    /** A video where the server picks the first audio and the first subtitle stream. */
    private fun video(audio: List<MediaStream>, subtitles: List<MediaStream>, chosen: MediaStream?) =
        mockk<RemoteJellyfinMediaSource> {
            every { audioStreams } returns audio
            every { subtitleStreams } returns subtitles
            every { selectedAudioStream } returns audio.first()
            every { selectedAudioStreamIndex } returns audio.first().index
            every { selectedSubtitleStream } returns chosen
            every { selectedSubtitleStreamIndex } returns (chosen?.index ?: -1)
            every { sourceInfo } returns mockk { every { id } returns "source" }
        }

    private fun requests(
        previous: RemoteJellyfinMediaSource,
        next: RemoteJellyfinMediaSource,
        remember: RememberTracks = RememberTracks(audio = true, subtitles = true),
    ): List<List<Any?>> {
        val asked = mutableListOf<List<Any?>>()
        runBlocking {
            resolveKeepingTracks(previous, remember, { known }) { id, audio, subtitle ->
                asked += listOf(id, audio, subtitle)
                Result.success(next)
            }
        }
        return asked
    }

    // Les pistes lues d'avance sur la fiche de la vidéo, null quand on ne les a pas
    private var known: MediaSourceInfo? = null

    private val japanese = stream(1, "jpn")
    private val english = stream(2, "eng")
    private val french = stream(3, "fre")
    private val next = video(listOf(japanese), listOf(english, french), english)

    @Test
    fun `l'épisode suivant est redemandé avec les sous-titres français choisis`() {
        val previous = video(listOf(japanese), listOf(english, french), french)

        requests(previous, next) shouldBe listOf(listOf(null, null, null), listOf("source", 1, 3))
    }

    @Test
    fun `les pistes connues d'avance, la lecture n'est demandée qu'une fois`() {
        val previous = video(listOf(japanese), listOf(english, french), french)
        val tracks = listOf(
            MediaStreamType.AUDIO to japanese,
            MediaStreamType.SUBTITLE to english,
            MediaStreamType.SUBTITLE to french,
        ).map { (kind, stream) -> stream.also { every { it.type } returns kind } }
        known = mockk {
            every { id } returns "source"
            every { mediaStreams } returns tracks
        }

        requests(previous, next) shouldBe listOf(listOf("source", 1, 3))
    }

    @Test
    fun `les sous-titres coupés le restent`() {
        val previous = video(listOf(japanese), listOf(english), null)

        requests(previous, next).last() shouldBe listOf("source", 1, -1)
    }

    @Test
    fun `une seule demande quand le serveur choisit déjà bien, ou quand le compte ne mémorise pas`() {
        val same = video(listOf(japanese), listOf(english, french), english)
        val other = video(listOf(japanese), listOf(english, french), french)

        requests(same, next).size shouldBe 1
        requests(other, next, RememberTracks(audio = false, subtitles = false)).size shouldBe 1
    }

    @Test
    fun `la piste forcée est préférée à la piste complète de la même langue`() {
        val full = stream(1, "fre")
        val forced = stream(2, "fre", forced = true)

        matchingStream(stream(7, "fre", forced = true), listOf(full, forced)) shouldBe forced
        matchingStream(stream(7, "ger"), listOf(full, forced)) shouldBe null
    }
}
