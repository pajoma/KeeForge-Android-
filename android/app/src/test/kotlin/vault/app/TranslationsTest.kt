package vault.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class TranslationsTest {
    private val locales = listOf("de", "fr", "es", "it", "ru", "ja", "zh-rCN", "zh-rTW")
    private val placeholder = Regex("""%\d+\$[sd]""")

    private fun texts(folder: String): Map<String, String> {
        val file = File("src/main/res/$folder/strings.xml")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        fun elements(name: String) = root.getElementsByTagName(name).let { list -> (0 until list.length).map { list.item(it) as Element } }
        return elements("string").filter { it.getAttribute("translatable") != "false" }.associate { it.getAttribute("name") to it.textContent } +
            elements("plurals").associate { it.getAttribute("name") to it.getElementsByTagName("item").run { item(length - 1).textContent } }
    }

    @Test
    fun `every text is translated into every locale with the same placeholders`() {
        val english = texts("values")
        assertTrue(english.size > 100)
        for (locale in locales) {
            val translated = texts("values-$locale")
            assertEquals(locale, english.keys, translated.keys)
            for ((name, text) in english) {
                assertTrue("$locale/$name is empty", translated.getValue(name).isNotBlank())
                assertEquals("$locale/$name", placeholder.findAll(text).map { it.value }.toSet(), placeholder.findAll(translated.getValue(name)).map { it.value }.toSet())
            }
        }
    }
}
