package org.jellyfin.mobile.app

import android.content.Context
import android.content.SharedPreferences
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.mobile.utils.Constants
import org.junit.jupiter.api.Test

class AssDirectPlayDefaultTest {
    private fun preferences(stored: Map<String, Boolean>): AppPreferences {
        val shared = mockk<SharedPreferences>()
        every { shared.getString(any(), any()) } answers { secondArg() }
        every { shared.getBoolean(any(), any()) } answers { stored[firstArg<String>()] ?: secondArg() }
        val context = mockk<Context>()
        every { context.packageName } returns "test"
        every { context.getSharedPreferences(any(), any()) } returns shared
        return AppPreferences(context)
    }

    @Test
    fun `les sous-titres ASS sont lus sans conversion par defaut`() {
        preferences(emptyMap()).exoPlayerDirectPlayAss shouldBe true
    }

    @Test
    fun `une case decochee a la main reste decochee`() {
        preferences(mapOf(Constants.PREF_EXOPLAYER_DIRECT_PLAY_ASS to false)).exoPlayerDirectPlayAss shouldBe false
    }
}
