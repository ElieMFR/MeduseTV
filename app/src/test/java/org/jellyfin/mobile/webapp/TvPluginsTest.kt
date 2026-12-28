package org.jellyfin.mobile.webapp

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test

/** Les sous-titres du lecteur web (`/Videos/.../Stream.js`) ne sont pas un plugin. */
class TvPluginsTest {
    // Une TV où l'ancienne version a déjà retenu « Videos », et où tout est décoché
    private val preferences = mockk<SharedPreferences>(relaxed = true) {
        every { getStringSet(any(), any()) } returns setOf("Videos", "MediaCarousel")
        every { getBoolean(any(), any()) } returns false
    }
    private val context = mockk<Context> {
        every { packageName } returns "org.jellyfin.mobile.tv"
        every { getSharedPreferences(any(), any()) } returns preferences
    }

    private fun address(vararg segments: String) = mockk<Uri> {
        every { scheme } returns "https"
        every { host } returns "jf.exemple.org"
        every { port } returns -1
        every { path } returns segments.joinToString("/", prefix = "/")
        every { pathSegments } returns segments.toList()
        every { lastPathSegment } returns segments.lastOrNull()
    }

    @Test
    fun `pas de case Videos dans les reglages`() {
        TvPlugins.seen(context) shouldBe listOf("MediaCarousel")
    }

    @Test
    fun `un plugin retire du serveur quitte la liste au second chargement`() {
        val sets = mutableMapOf<String, Set<String>>()
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.putStringSet(any(), any()) } answers {
            sets[firstArg()] = secondArg<Set<String>>().toSet()
            editor
        }
        every { preferences.getStringSet(any(), any()) } answers { sets[firstArg()] ?: emptySet() }
        every { preferences.edit() } returns editor
        fun load(vararg plugins: String) {
            TvPlugins.onWebAppLoad()
            plugins.forEach { TvPlugins.intercept(context, address(), address(it, "script.js")) }
        }

        load("NotifySync", "XFusion")
        load("NotifySync")
        TvPlugins.seen(context) shouldBe listOf("NotifySync", "XFusion")

        load("NotifySync")
        TvPlugins.seen(context) shouldBe listOf("NotifySync")
    }

    @Test
    fun `les sous-titres ne sont jamais bloques`() {
        val subtitles = address("Videos", "abc", "def", "Subtitles", "2", "0", "Stream.js")
        TvPlugins.intercept(context, address(), subtitles) shouldBe null
    }
}
