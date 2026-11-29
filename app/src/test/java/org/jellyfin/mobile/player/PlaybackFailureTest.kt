package org.jellyfin.mobile.player

import androidx.media3.common.PlaybackException
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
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
