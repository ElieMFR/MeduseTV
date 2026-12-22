package org.jellyfin.mobile.bridge

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.channels.Channel
import org.jellyfin.mobile.player.interaction.PlayerEvent
import org.jellyfin.mobile.player.interaction.ServerMessage

// Les messages du serveur arrivent à la page web, cachée derrière le lecteur interne
class ServerMessageTest : FunSpec({
    test("le titre et le texte du serveur sont transmis au lecteur avec leur durée") {
        val channel = mockk<Channel<PlayerEvent>>(relaxed = true)
        val sent = mutableListOf<PlayerEvent>()
        every { channel.trySend(capture(sent)) } returns mockk(relaxed = true)

        NativePlayer(mockk(), mockk(), channel).showMessage("Direct", " Le fournisseur ne répond pas… ", 5_000)

        sent shouldBe listOf(PlayerEvent.ShowMessage(ServerMessage("Direct\nLe fournisseur ne répond pas…", 5_000)))
    }

    test("un message vide n'affiche rien") {
        val channel = mockk<Channel<PlayerEvent>>(relaxed = true)

        NativePlayer(mockk(), mockk(), channel).showMessage(null, "  ", 5_000)

        verify(exactly = 0) { channel.trySend(any()) }
    }

    test("sans durée ou avec une durée excessive, le message finit par disparaître") {
        ServerMessage.of(null, "a", 0)?.durationMs shouldBe 8_000
        ServerMessage.of(null, "a", 10)?.durationMs shouldBe 2_000
        ServerMessage.of(null, "a", 3_600_000)?.durationMs shouldBe 30_000
    }
})
