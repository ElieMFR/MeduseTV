package org.jellyfin.mobile.player

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.media3.exoplayer.video.MediaCodecVideoDecoderException
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.jellyfin.mobile.R
import org.junit.jupiter.api.Test

/** Panne du lecteur intégré : une fois les relances épuisées, un message clair puis le retour à la fiche. */
class PlaybackFailureTest {
    private val actions = mutableListOf<Any>()

    private fun fail(errorCode: Int, retried: Boolean) = runBlocking {
        retryOrLeave(errorCode, retry = { retried }, showMessage = { actions += it }, leave = { actions += "fiche" })
    }

    @Test
    fun `une relance en cours ne montre rien et garde le lecteur`() {
        fail(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, retried = true)

        actions.shouldBeEmpty()
    }

    @Test
    fun `vidéo introuvable ou serveur muet, le message précède le retour à la fiche`() {
        listOf(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        ).forEach { errorCode ->
            actions.clear()

            fail(errorCode, retried = false)

            actions.shouldContainExactly(R.string.player_error_playback_interrupted, "fiche")
        }
    }

    @Test
    fun `vidéo illisible par l'appareil`() {
        fail(PlaybackException.ERROR_CODE_DECODING_FAILED, retried = false)

        actions.shouldContainExactly(R.string.player_error_unsupported_content, "fiche")
    }

    @Test
    fun `autre panne`() {
        fail(PlaybackException.ERROR_CODE_UNSPECIFIED, retried = false)

        actions.shouldContainExactly(R.string.player_error_unspecific_exception, "fiche")
    }
}

/** Serveur en panne : un message pendant l'attente, puis l'abandon dans un délai total borné. */
class PlaybackOutageTest {
    private val outage = PlaybackOutage()

    @Test
    fun `un tampon normal, un saut ou un disque lent sans erreur ne montrent rien`() {
        outage.onStalled(0).shouldBeNull()
        outage.onStalled(60_000).shouldBeNull()
    }

    @Test
    fun `une erreur pendant que le tampon se vide ne montre rien avant le blocage`() {
        outage.onLoadError(1_000).shouldBeNull()

        outage.onStalled(3_000) shouldBe 3_000 + SERVER_GIVE_UP_MS
    }

    @Test
    fun `serveur muet, l'attente part de la première erreur du chargement bloqué`() {
        outage.onStalled(0).shouldBeNull()

        outage.onLoadError(8_000) shouldBe 28_000L
    }

    @Test
    fun `les nouveaux essais ne repoussent pas l'abandon, même espacés de plus de 30 s`() {
        outage.onStalled(0)
        outage.onLoadError(0)

        outage.onLoadError(9_000) shouldBe SERVER_GIVE_UP_MS
        outage.onStalled(10_000) shouldBe SERVER_GIVE_UP_MS
        outage.onLoadError(45_000) shouldBe SERVER_GIVE_UP_MS
    }

    @Test
    fun `la reprise de la lecture efface l'attente et l'erreur passée`() {
        outage.onStalled(0)
        outage.onLoadError(8_000)

        outage.onResumed()

        outage.onStalled(9_000).shouldBeNull()
        outage.onLoadError(12_000) shouldBe 12_000 + SERVER_GIVE_UP_MS
    }

    @Test
    fun `une vieille erreur ne compte plus lors d'un blocage tardif`() {
        outage.onLoadError(0)

        outage.onStalled(60_000).shouldBeNull()
    }

    @Test
    fun `seules les pannes de lecture à distance font attendre, pas le décodeur`() {
        isServerError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) shouldBe true
        isServerError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) shouldBe true
        isServerError(PlaybackException.ERROR_CODE_DECODING_FAILED) shouldBe false
        isServerError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) shouldBe false
    }

    @Test
    fun `un sous-titre externe introuvable ne compte pas`() {
        isVideoLoadError(C.TRACK_TYPE_UNKNOWN, "/Videos/1/stream.mkv") shouldBe true
        isVideoLoadError(C.TRACK_TYPE_TEXT, "/Videos/1/stream.mkv") shouldBe false
        isVideoLoadError(C.TRACK_TYPE_UNKNOWN, "/Videos/1/2/Subtitles/3/0/Stream.vtt") shouldBe false
    }

    @Test
    fun `un décodeur vidéo qui refuse le flux mène tout de suite au transcodage`() {
        // La Philips (décodeur MTK) refuse un H.264 niveau 5.1 remuxé : le même flux relancé échoue à chaque fois
        fallbackFlags(attempt = 1, videoDecoderFailed = true) shouldBe FallbackFlags(directPlay = false, directStream = false, allowVideoStreamCopy = false)
    }

    @Test
    fun `les autres pannes gardent les relances progressives`() {
        fallbackFlags(1, videoDecoderFailed = false) shouldBe FallbackFlags(directPlay = null, directStream = null)
        fallbackFlags(2, videoDecoderFailed = false) shouldBe FallbackFlags(directPlay = false, directStream = null)
        fallbackFlags(3, videoDecoderFailed = false) shouldBe FallbackFlags(directPlay = false, directStream = false)
    }

    @Test
    fun `seul un refus du décodeur vidéo compte, pas celui de l'audio`() {
        isVideoDecoderFailure(mockk<MediaCodecVideoDecoderException>()) shouldBe true
        isVideoDecoderFailure(mockk<MediaCodecDecoderException>()) shouldBe false
        isVideoDecoderFailure(null) shouldBe false
    }

    @Test
    fun `le ré-encodage ne dépasse jamais le débit du fichier`() {
        reencodeBitrate(requested = 120_000_000, sourceBitrate = 7_707_324) shouldBe 7_707_324
        reencodeBitrate(requested = 3_000_000, sourceBitrate = 7_707_324) shouldBe 3_000_000
        reencodeBitrate(requested = null, sourceBitrate = 7_707_324) shouldBe 7_707_324
        reencodeBitrate(requested = 8_000_000, sourceBitrate = null) shouldBe 8_000_000
        reencodeBitrate(requested = null, sourceBitrate = null) shouldBe null
    }
}
