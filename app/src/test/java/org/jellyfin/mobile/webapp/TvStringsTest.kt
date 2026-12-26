package org.jellyfin.mobile.webapp

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.io.File

/** Les textes de la version TV existent en anglais (par défaut) et en français. */
class TvStringsTest {
    private fun strings(folder: String) = File("src/main/res/$folder/strings_tv_update.xml")
        .takeIf(File::exists)
        ?.readText()
        ?.let { Regex("""<string name="(\w+)">(.*?)</string>""").findAll(it) }
        ?.associate { it.groupValues[1] to it.groupValues[2] }
        .orEmpty()

    private val variables = Regex("""%\d\$[sd]""")

    @Test
    fun `chaque texte TV a son francais, avec les memes variables`() {
        val english = strings("values")
        val french = strings("values-fr")
        french.keys shouldBe english.keys
        english.forEach { (name, text) ->
            variables.findAll(french.getValue(name)).map { it.value }.toList() shouldBe
                variables.findAll(text).map { it.value }.toList()
        }
    }

    @Test
    fun `le texte par defaut n'est pas en francais`() {
        val restes = strings("values").filterValues { text ->
            text.replace("Méduse", "").any { it in "éèêàçùîô" }
        }
        restes.keys shouldBe emptySet<String>()
    }
}
