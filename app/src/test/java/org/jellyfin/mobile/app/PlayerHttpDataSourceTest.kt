package org.jellyfin.mobile.app

import android.net.TrafficStats
import android.net.Uri
import android.text.TextUtils
import androidx.media3.datasource.DataSpec
import com.sun.net.httpserver.HttpServer
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.InetSocketAddress

/**
 * Le cache disque des images (`HttpResponseCache`) vaut pour toute l'appli : sans « no-store » sur la demande, la vidéo
 * lue par le lecteur intégré y était recopiée en entier.
 */
class PlayerHttpDataSourceTest {
    @BeforeEach
    fun setUp() {
        // Dans les tests unitaires les classes Android sont des coquilles vides : media3 appelle TextUtils
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
        mockkStatic(TrafficStats::class)
        every { TrafficStats.setThreadStatsTag(any()) } returns Unit
        every { TrafficStats.clearThreadStatsTag() } returns Unit
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(TextUtils::class)
        unmockkStatic(TrafficStats::class)
    }

    @Test
    fun `les flux du lecteur demandent a ne pas etre gardes en cache`() {
        var cacheControl: String? = null
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/video") { exchange ->
            cacheControl = exchange.requestHeaders.getFirst("Cache-Control")
            exchange.sendResponseHeaders(200, 1)
            exchange.responseBody.use { it.write(0) }
        }
        server.start()
        try {
            val uri = mockk<Uri>()
            every { uri.toString() } returns "http://${server.address.hostString}:${server.address.port}/video"
            val source = playerHttpDataSourceFactory("test").createDataSource()
            source.open(DataSpec.Builder().setUri(uri).build())
            source.close()
        } finally {
            server.stop(0)
        }

        cacheControl shouldBe "no-store"
    }
}
