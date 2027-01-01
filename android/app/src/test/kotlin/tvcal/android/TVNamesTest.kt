package tvcal.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * What the TV shows (its menus, controls and picture modes) has two forms in every language (AppText.name): the
 * English one, NAME, and the one in the language with the English beside it, NAME_in_language. In English the second is
 * the first again. The two must ask for the same arguments, or a TV answered one way formats differently.
 */
class TVNamesTest {
    private val folders = listOf("values", "values-de", "values-es", "values-fr", "values-ja", "values-ko", "values-pl",
        "values-pt-rBR", "values-b+zh+Hans", "values-b+zh+Hant")

    private fun read(dir: String): Map<String, String> {
        val out = HashMap<String, String>()
        for (root in listOf("src/main/res", "src/lab/res")) {
            File("$root/$dir").listFiles { f -> f.name.startsWith("strings_") }?.forEach { f ->
                val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).documentElement.childNodes
                for (n in 0 until nodes.length) {
                    val e = nodes.item(n) as? Element ?: continue
                    if (e.tagName == "string") out[e.getAttribute("name")] = e.textContent
                }
            }
        }
        return out
    }

    private val english = read("values")
    private val twins = english.keys.filter { it.endsWith("_in_language") }.sorted()

    private val placeholder = Regex("""%(\d+)\$([sd])""")
    private fun placeholders(t: String) = placeholder.findAll(t).map { it.value }.sorted().toList()

    @Test fun namesHaveTheirTwoForms() {
        assertTrue("names with two forms: ${twins.size}", twins.size >= 100)
        val faults = ArrayList<String>()
        for (t in twins) {
            val name = t.removeSuffix("_in_language")
            if (name !in english) faults += "values: $t has no English form $name"
            if (english[t] != "@string/$name") faults += "values: $t is \"${english[t]}\", not the English form (@string/$name)"
        }
        for (dir in folders - "values") {
            val texts = read(dir)
            for ((t, text) in texts.filterKeys { it.endsWith("_in_language") }) {
                val name = t.removeSuffix("_in_language")
                if (t !in english) faults += "$dir: $t is a form the English does not have"
                val e = texts[name] ?: english[name] ?: continue
                val l = if (text.startsWith("@string/")) texts[text.removePrefix("@string/")] ?: english[text.removePrefix("@string/")] ?: "" else text
                if (placeholders(l) != placeholders(e)) faults += "$dir: $t asks for ${placeholders(l)}, $name for ${placeholders(e)}"
            }
        }
        assertEquals(emptyList<String>(), faults)
    }
}
