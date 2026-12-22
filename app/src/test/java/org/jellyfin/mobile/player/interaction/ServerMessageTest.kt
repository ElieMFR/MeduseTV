package org.jellyfin.mobile.player.interaction

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.sdk.model.api.GeneralCommand
import org.jellyfin.sdk.model.api.GeneralCommandType

class ServerMessageTest : FunSpec({
    fun command(type: GeneralCommandType, vararg values: Pair<String, String?>): GeneralCommand {
        val command = mockk<GeneralCommand>()
        every { command.name } returns type
        every { command.arguments } returns mapOf(*values)
        return command
    }

    test("le titre et le texte du serveur sont repris avec leur durée") {
        val message = command(
            GeneralCommandType.DISPLAY_MESSAGE,
            "Header" to "Direct",
            "Text" to " Le fournisseur ne répond pas… ",
            "TimeoutMs" to "5000",
        )

        ServerMessage.from(message) shouldBe ServerMessage("Direct\nLe fournisseur ne répond pas…", 5_000)
    }

    test("un autre ordre ou un message vide n'affiche rien") {
        ServerMessage.from(command(GeneralCommandType.MOVE_UP)) shouldBe null
        ServerMessage.from(command(GeneralCommandType.DISPLAY_MESSAGE, "Text" to "  ")) shouldBe null
        ServerMessage.from(null) shouldBe null
    }

    test("sans durée ou avec une durée excessive, le message finit par disparaître") {
        ServerMessage.of(null, "a", 0)?.durationMs shouldBe 8_000
        ServerMessage.of(null, "a", 10)?.durationMs shouldBe 2_000
        ServerMessage.of(null, "a", 3_600_000)?.durationMs shouldBe 30_000
    }
})
