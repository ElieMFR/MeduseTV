package org.jellyfin.mobile.player.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TrickplaySheetsTest {
    private val loads = mutableListOf<Pair<Int, (String?) -> Unit>>()
    private val shown = mutableListOf<String>()
    private val sheets = TrickplaySheets<String>({ index, done -> loads += index to done }, { shown += it })

    private fun started() = loads.map { it.first }

    @Test
    fun `la vignette n'est jamais agrandie, même sur un film large`() {
        assertEquals(320 to 134, trickplayDisplaySize(320, 134, 180))
        assertEquals(320 to 180, trickplayDisplaySize(320, 180, 180))
        assertEquals(240 to 180, trickplayDisplaySize(320, 240, 180))
    }

    @Test
    fun `les pas suivants n'interrompent pas le chargement commencé`() {
        repeat(5) { sheets.request(0) }
        assertEquals(listOf(0), started())
        loads[0].second("planche 0")
        assertEquals(listOf("planche 0"), shown)
    }

    @Test
    fun `une planche chargée sert aussitôt à chaque pas`() {
        sheets.request(0)
        loads[0].second("planche 0")
        sheets.request(0)
        assertEquals(listOf("planche 0", "planche 0"), shown)
        assertEquals(listOf(0), started())
    }

    @Test
    fun `la planche demandée entretemps est chargée ensuite`() {
        sheets.request(0)
        sheets.request(1)
        sheets.request(2)
        loads[0].second("planche 0")
        assertEquals(listOf(0, 2), started())
        loads[1].second("planche 2")
        assertEquals(listOf("planche 2"), shown)
    }

    @Test
    fun `rien ne s'affiche après l'arrêt, mais la planche est gardée`() {
        sheets.request(0)
        sheets.release()
        loads[0].second("planche 0")
        assertEquals(emptyList<String>(), shown)
        sheets.request(0)
        assertEquals(listOf("planche 0"), shown)
    }

    @Test
    fun `un échec est retenté au pas suivant`() {
        sheets.request(0)
        loads[0].second(null)
        sheets.request(0)
        assertEquals(listOf(0, 0), started())
    }

    @Test
    fun `la réponse de l'ancienne vidéo est ignorée`() {
        sheets.request(0)
        sheets.reset()
        sheets.request(0)
        loads[0].second("ancienne")
        loads[1].second("nouvelle")
        assertEquals(listOf("nouvelle"), shown)
    }
}
