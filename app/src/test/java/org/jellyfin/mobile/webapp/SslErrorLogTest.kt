package org.jellyfin.mobile.webapp

import android.net.Uri
import android.net.http.SslError
import android.util.Log
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import timber.log.Timber

/** Une erreur de certificat ne doit pas écrire l'adresse complète (jeton, paramètres) au journal. */
class SslErrorLogTest {
    @AfterEach
    fun tearDown() {
        Timber.uprootAll()
        unmockkAll()
    }

    @Test
    fun `le journal ne garde que le code d'erreur et le chemin`() {
        val url = "https://exemple.invalid/Videos/flux?api_key=secret"
        mockkStatic(Uri::class)
        every { Uri.parse(url) } returns mockk { every { path } returns "/Videos/flux" }
        val error = mockk<SslError>()
        every { error.primaryError } returns 3
        every { error.url } returns url
        every { error.toString() } returns "primary error: 3 on URL: $url"
        var logged = ""
        Timber.plant(
            object : Timber.Tree() {
                // Les traces de mockk (niveaux inférieurs) citent les valeurs simulées : seules les erreurs comptent
                override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                    if (priority == Log.ERROR) logged += message
                }
            },
        )
        val client = mockk<JellyfinWebViewClient>()
        every { client.onReceivedSslError(any(), any(), any()) } answers { callOriginal() }

        client.onReceivedSslError(mockk(), mockk(relaxed = true), error)

        logged shouldContain "3"
        logged shouldContain "/Videos/flux"
        logged shouldNotContain "secret"
    }
}
