package org.jellyfin.mobile.player.ui

import android.view.Menu
import android.view.MenuItem
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test

class PlayerBubbleMenuTest {
    private fun item(id: Int, label: String, checked: Boolean) = mockk<MenuItem> {
        every { itemId } returns id
        every { title } returns label
        every { isChecked } returns checked
    }

    private fun menu(vararg items: MenuItem) = mockk<Menu> {
        every { size() } returns items.size
        every { getItem(any()) } answers { items[firstArg()] }
    }

    @Test
    fun `lines follow the menu and the remote lands on the current choice`() {
        val menu = menu(item(-1, "Aucun", false), item(2, "Français", true))

        val rows = menu.bubbleRows()

        rows shouldBe listOf(BubbleRow(-1, "Aucun"), BubbleRow(2, "Français", checked = true))
        focusedRow(rows) shouldBe 1
        menu.checkedTitle() shouldBe "Français"
    }

    @Test
    fun `without a choice the first line takes the remote`() {
        val menu = menu(item(1, "Vitesse de lecture", false))

        focusedRow(menu.bubbleRows()) shouldBe 0
        menu.checkedTitle() shouldBe ""
    }
}
