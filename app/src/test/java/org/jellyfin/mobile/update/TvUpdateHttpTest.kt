package org.jellyfin.mobile.update

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.junit.jupiter.api.Test
import java.net.ServerSocket
import kotlin.concurrent.thread

/** Un serveur de mises à jour en panne doit faire échouer la vérification, pas répondre « à jour ». */
class TvUpdateHttpTest {
    private val checker = TvUpdateChecker(mockk())

    /** Sert une seule réponse HTTP en local et passe son adresse à [block]. */
    private fun <T> withResponse(status: String, body: String, block: (String) -> T): T =
        ServerSocket(0).use { server ->
            val serving = thread {
                server.accept().use { socket ->
                    val request = socket.getInputStream().bufferedReader()
                    while (!request.readLine().isNullOrEmpty()) Unit
                    socket.getOutputStream().write(
                        "HTTP/1.1 $status\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray(),
                    )
                }
            }
            block("http://127.0.0.1:${server.localPort}/releases/latest").also { serving.join() }
        }

    @Test
    fun `reponse normale lue en entier`() {
        withResponse("200 OK", "{}") { checker.httpGet(it) } shouldBe "{}"
    }

    @Test
    fun `serveur en panne, la verification echoue`() {
        withResponse("502 Bad Gateway", "") { url -> shouldThrow<IllegalStateException> { checker.httpGet(url) } }
    }
}
