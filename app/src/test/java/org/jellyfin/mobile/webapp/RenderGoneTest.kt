package org.jellyfin.mobile.webapp

import android.content.Context
import android.os.SystemClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import org.jellyfin.mobile.bridge.NativeInterface
import org.jellyfin.mobile.events.ActivityEventHandler
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

/** Le moteur web s'arrête pendant une lecture : la page est remplacée, plus rien ne joue. */
class RenderGoneTest {
    @AfterEach
    fun tearDown() {
        stopKoin()
        unmockkAll()
    }

    @Test
    fun `la notification de lecture est prévenue de l'arrêt`() {
        // NativeInterface lit ce gestionnaire dès sa création
        startKoin { modules(module { single { mockk<ActivityEventHandler>() } }) }
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } returns 100_000L
        mockkConstructor(NativeInterface::class)
        every { anyConstructed<NativeInterface>().hideMediaSession() } returns true
        val fragment = mockk<WebViewFragment>()
        every { fragment.isAdded } returns true
        every { fragment.requireContext() } returns mockk<Context>()
        every { fragment["replacePage"]() } returns Unit
        every { fragment["recreateAfterRenderProcessGone"]() } answers { callOriginal() }

        WebViewFragment::class.java.getDeclaredMethod("recreateAfterRenderProcessGone").apply { isAccessible = true }
            .invoke(fragment)

        verify(exactly = 1) { anyConstructed<NativeInterface>().hideMediaSession() }
    }
}
