package org.jellyfin.mobile.player.ui

import android.widget.TextView
import androidx.media3.ui.TimeBar
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jellyfin.mobile.R
import org.jellyfin.sdk.model.DateTime
import org.jellyfin.sdk.model.api.BaseItemDto
import org.junit.jupiter.api.Test

/** En direct : la barre suit l'émission, et avancer ou reculer n'affiche plus de temps. */
class LiveBarTest {
    private fun at(hour: Int, minute: Int) = DateTime.of(2026, 12, 27, hour, minute)

    private val program = mockk<BaseItemDto> {
        every { startDate } returns at(13, 0)
        every { endDate } returns at(14, 0)
    }

    @Test
    fun `la barre va du début à la fin de l'émission`() {
        val live = LiveProgram().apply { reset(program) }

        live.progress(at(13, 15)) shouldBe (900_000L to 3_600_000L)
        live.progress(at(14, 0)).shouldBeNull()
        LiveProgram().progress(at(13, 15)).shouldBeNull()
    }

    @Test
    fun `sans guide, la barre reste vide`() {
        val bar = mockk<TimeBar>(relaxed = true)

        bar.showProgram(null)

        verify { bar.setDuration(0) }
        verify { bar.setPosition(0) }
    }

    @Test
    fun `en direct, la pastille ne dit que le saut`() {
        val view = mockk<TextView>(relaxed = true)
        every { view.layoutParams } returns mockk<android.widget.FrameLayout.LayoutParams>(relaxed = true)

        SeekPill(view).show(30_000, null)

        verify { view.context.getString(R.string.player_seek_pill_forward_live, 30) }
    }
}
