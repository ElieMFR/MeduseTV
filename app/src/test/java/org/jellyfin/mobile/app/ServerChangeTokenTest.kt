package org.jellyfin.mobile.app

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.jellyfin.mobile.data.dao.ServerDao
import org.jellyfin.mobile.data.entity.ServerEntity
import org.jellyfin.sdk.api.client.ApiClient
import org.junit.jupiter.api.Test

/** Le jeton de connexion d'un serveur n'est jamais gardé pour un autre. */
class ServerChangeTokenTest {
    private var address: String? = "http://ancien:8096"
    private var token: String? = "jeton-ancien"

    private val apiClient = mockk<ApiClient> {
        every { baseUrl } answers { address }
        every { accessToken } answers { token }
        every { clientInfo } returns mockk()
        every { deviceInfo } returns mockk()
        every { update(any(), any(), any(), any()) } answers {
            address = firstArg()
            token = secondArg()
        }
    }
    private val serverDao = mockk<ServerDao> {
        every { getServerByHostname(any()) } returns mockk(relaxed = true)
        every { setLastUsed(any(), any()) } just runs
    }

    private fun connectTo(hostname: String) = runBlocking {
        ApiClientController(mockk(relaxed = true), mockk(), apiClient, serverDao, mockk()).setupServer(hostname)
    }

    @Test
    fun `le serveur choisi devient le dernier utilisé`() {
        connectTo("http://nouveau:8096")

        verify(exactly = 1) { serverDao.setLastUsed(0, any()) }
    }

    @Test
    fun `le serveur en cours reste dans la liste proposée`() {
        val courant = ServerEntity(1, "http://ancien:8096", 2)
        val autre = ServerEntity(2, "http://autre:8096", 1)
        every { serverDao.getAllServers() } returns listOf(courant, autre)
        val preferences = mockk<AppPreferences> { every { currentServerId } returns 1L }

        val liste = runBlocking {
            ApiClientController(preferences, mockk(), apiClient, serverDao, mockk()).loadPreviouslyUsedServers()
        }

        liste shouldBe listOf(courant, autre)
    }

    @Test
    fun `une autre adresse efface le jeton`() {
        connectTo("http://nouveau:8096")

        address shouldBe "http://nouveau:8096"
        token shouldBe null
    }

    @Test
    fun `la même adresse garde le jeton`() {
        connectTo("http://ancien:8096")

        token shouldBe "jeton-ancien"
    }
}
