package tvcal.android.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The set-up checklist splits a line that holds two settings ("Gamma: BT.1886, Colour Temperature: Warm 50") into
 * one row each, at ASCII ", ". Every line of every language, in both forms of the TV's names, gives the rows its
 * English gives.
 */
class ChecklistRowsTest {
    private val folders = listOf("values-de", "values-es", "values-fr", "values-ja", "values-ko", "values-pl",
        "values-pt-rBR", "values-b+zh+Hans", "values-b+zh+Hant")

    private fun read(dir: String): Map<String, String> {
        val out = HashMap<String, String>()
        File("src/main/res/$dir").listFiles { f -> f.name.startsWith("strings_") }?.forEach { f ->
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).documentElement.childNodes
            for (n in 0 until nodes.length) {
                val e = nodes.item(n) as? Element ?: continue
                if (e.tagName == "string") out[e.getAttribute("name")] = e.textContent.replace("\\'", "'")
            }
        }
        return out
    }

    /** The texts Brand.extras makes its lines from. */
    private val lines: List<String> by lazy {
        val brands = File("src/main/kotlin/tvcal/android/storage/Brands.kt").readText()
        val extras = brands.substring(brands.indexOf("fun extras("), brands.indexOf("fun setup("))
        Regex("""R\.string\.([a-z0-9_]+)""").findAll(extras).map { it.groupValues[1] }.distinct().toList()
    }

    private fun rows(text: String) = settingRows(listOf(text)).size

    @Test fun aLineWithTwoSettingsGivesTwoRowsInEveryLanguage() {
        assertTrue("checklist lines: ${lines.size}", lines.size >= 15)
        val english = read("values")
        val faults = ArrayList<String>()
        for (dir in folders) {
            val texts = read(dir)
            fun text(name: String): String? {
                val t = texts[name] ?: english[name] ?: return null
                return if (t.startsWith("@string/")) text(t.removePrefix("@string/")) else t
            }
            for (name in lines) {
                val want = rows(english.getValue(name))
                for (form in listOf(name, name + "_in_language")) {
                    val t = text(form) ?: continue
                    if (rows(t) != want) faults += "$dir $form: ${rows(t)} rows, English $want: $t"
                }
            }
        }
        assertEquals(emptyList<String>(), faults)
    }
}
