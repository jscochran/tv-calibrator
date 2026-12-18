package tvcal.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The texts in the ten languages, read from the resource files: every language has every text the app
 * reads, with the same placeholders, its own plural forms, and a form that Android can format.
 * (Android's lint finds some of this too, but only in a build: this runs with the unit tests.)
 */
class LanguagesTest {
    private val languages = mapOf(
        "de" to "values-de", "es" to "values-es", "fr" to "values-fr", "ja" to "values-ja", "ko" to "values-ko",
        "pl" to "values-pl", "pt-BR" to "values-pt-rBR", "zh-Hans" to "values-b+zh+Hans", "zh-Hant" to "values-b+zh+Hant",
    )

    /** The plural forms a language has (CLDR): Android asks for "other" always and for the others a language needs. */
    private val required = mapOf(
        "de" to setOf("one", "other"), "es" to setOf("one", "other"), "fr" to setOf("one", "other"),
        "pt-BR" to setOf("one", "other"), "pl" to setOf("one", "few", "many", "other"),
        "ja" to setOf("other"), "ko" to setOf("other"), "zh-Hans" to setOf("other"), "zh-Hant" to setOf("other"),
    )
    private val allowed = required.mapValues { (k, v) ->
        if (k == "es" || k == "fr" || k == "pt-BR") v + "many" else v
    }

    private class Text(val plural: Map<String, String>?, val string: String?, val translatable: Boolean = true) {
        val any: String get() = string ?: plural!!.getValue("other")
    }

    private fun unescape(t: String) = t.replace("\\n", "\n").replace("\\'", "'").replace("\\\"", "\"")
        .replace("\\u0020", " ").replace("\\@", "@").replace("\\?", "?").replace("\\\\", "\\")

    /** The texts of one folder; none at all is a fault, so that no case passes with nothing to check. */
    private fun read(dir: String): Map<String, Text> = readFiles(dir).also { assertTrue("$dir: no texts", it.size > 700) }

    private fun readFiles(dir: String): Map<String, Text> {
        val out = HashMap<String, Text>()
        for (root in listOf("src/main/res", "src/lab/res")) {
            File("$root/$dir").listFiles { f -> f.name.startsWith("strings_") && f.name != "strings_name.xml" }?.forEach { f ->
                val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f)
                val nodes = doc.documentElement.childNodes
                for (n in 0 until nodes.length) {
                    val e = nodes.item(n) as? Element ?: continue
                    when (e.tagName) {
                        "string" -> out[e.getAttribute("name")] =
                            Text(null, unescape(e.textContent), translatable = e.getAttribute("translatable") != "false")
                        "plurals" -> {
                            val items = e.getElementsByTagName("item")
                            out[e.getAttribute("name")] = Text(
                                (0 until items.length).associate {
                                    val i = items.item(it) as Element
                                    i.getAttribute("quantity") to unescape(i.textContent)
                                },
                                null,
                            )
                        }
                    }
                }
            }
        }
        // A text that is another one ("@string/name") reads that one, in its own folder or else in the English.
        fun target(name: String): Text? {
            val t = out[name] ?: return null
            val ref = t.string?.takeIf { it.startsWith("@string/") }?.removePrefix("@string/") ?: return t
            return if (ref in out) target(ref) else english[ref]
        }
        return out.keys.associateWith { target(it) ?: error("$dir: $it names a text there is not") }
    }

    private val placeholder = Regex("""%(\d+)\$([sd])""")
    private fun placeholders(t: String) = placeholder.findAll(t).map { it.groupValues[1] + it.groupValues[2] }.sorted().toList()

    /** Android's formatter takes a % only as %% or as a numbered placeholder. */
    private fun formats(t: String) = !Regex("""%(?!%|\d+\$[sd])""").containsMatchIn(t.replace("%%", ""))

    private fun format(t: String, e: String): String {
        val args = placeholder.findAll(e).map { it.groupValues[1].toInt() to it.groupValues[2] }.sortedBy { it.first }
            .map { if (it.second == "d") 7 as Any else "x" as Any }.toList()
        return String.format(Locale.US, t, *args.toTypedArray())
    }

    private val english: Map<String, Text> by lazy { read("values") }

    /** Every Kotlin file of the app, its lab edition and the kit. */
    private fun source(): String {
        val code = ArrayList<File>()
        for (root in listOf("src/main/kotlin", "src/lab/kotlin", "../calibrationkit/src/main/kotlin")) {
            File(root).walkTopDown().filter { it.extension == "kt" }.forEach(code::add)
        }
        assertTrue("the code", code.size > 50)
        return code.joinToString("\n") { it.readText() }
    }

    /**
     * The texts the engine's messages name: msg("key", ...), also a key chosen by a condition,
     * msg(if (x) "a" else "b", ...). They are looked up by name, so no build checks them.
     */
    private fun messageKeys(source: String) =
        Regex("""\bmsg\((?:if \([^()]*\) )?"([a-z0-9_]+)"(?: else "([a-z0-9_]+)")?""").findAll(source)
            .flatMap { listOf(it.groupValues[1], it.groupValues[2]) }.filter { it.isNotEmpty() }.toSortedSet()

    @Test fun messageKeysChosenByAConditionAreFound() {
        val keys = messageKeys(source())
        for (k in listOf("profile_summary", "profile_summary_imported", "kit_corrections_2pt", "kit_corrections_2pt_colours",
                         "kit_corrections_20pt", "kit_corrections_20pt_colours")) assertTrue(k, k in keys)
    }

    @Test fun everyLanguageHasEveryText() {
        for ((lang, dir) in languages) {
            val texts = read(dir)
            val toTranslate = english.filterValues { it.translatable }.keys
            assertEquals("$lang: missing texts", emptyList<String>(), (toTranslate - texts.keys).sorted())
            assertEquals("$lang: texts the English does not have", emptyList<String>(), (texts.keys - english.keys).sorted())
        }
    }

    @Test fun placeholdersAreTheEnglishOnes() {
        val faults = ArrayList<String>()
        for ((lang, dir) in languages) {
            val texts = read(dir)
            for ((name, e) in english) {
                val t = texts[name] ?: continue
                val want = placeholders(e.any)
                for ((q, text) in t.plural ?: mapOf("" to t.string!!)) {
                    if (placeholders(text) != want) faults += "$lang $name $q: ${placeholders(text)} but English has $want"
                }
            }
        }
        assertEquals(emptyList<String>(), faults)
    }

    @Test fun everyTextFormatsAndShowsNoDoublePercent() {
        val faults = ArrayList<String>()
        for ((lang, dir) in listOf("en" to "values") + languages.toList()) {
            val texts = if (lang == "en") english else read(dir)
            for ((name, t) in texts) {
                val e = english.getValue(name).any
                for ((q, text) in t.plural ?: mapOf("" to t.string!!)) {
                    if (placeholders(e).isEmpty()) {
                        // no arguments: the app asks for the text as it is, so a %% would show as %%
                        if ("%%" in text) faults += "$lang $name $q: %% in a text that is not formatted"
                    } else if (!formats(text)) {
                        faults += "$lang $name $q: a bare % in a formatted text"
                    } else {
                        runCatching { format(text, e) }.onFailure { faults += "$lang $name $q: ${it.message}" }
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), faults)
    }

    @Test fun pluralFormsAreTheLanguagesOwn() {
        val faults = ArrayList<String>()
        for ((lang, dir) in languages) {
            for ((name, t) in read(dir)) {
                val forms = t.plural?.keys ?: continue
                if (!forms.containsAll(required.getValue(lang))) faults += "$lang $name lacks ${required.getValue(lang) - forms}"
                if (!allowed.getValue(lang).containsAll(forms)) faults += "$lang $name has ${forms - allowed.getValue(lang)}"
            }
        }
        for ((name, t) in english) if (t.plural != null && t.plural.keys != setOf("one", "other")) faults += "en $name ${t.plural.keys}"
        assertEquals(emptyList<String>(), faults)
    }

    @Test fun everyTextIsReadBySomething() {
        val source = source()
        val reads = SourceReads.all()
        val named = reads.map { it.key }.toMutableSet()
        // a name's form in the language (NAME_in_language) is read only by a read that chooses the form (an argument of
        // AppText.name, tvName or joinNames, or a carrier of ids that TwoFormReadsTest lists and checks); a read through
        // AppText.get gives the English form alone
        named += reads.filter { SourceReads.choosesTheForm(it) }.map { it.key + "_in_language" }
        // a message is named in a msg( call, also inside a condition: msg(if (x) "a" else "b")
        Regex("""\bmsg\([^\n]*""").findAll(source).forEach { call ->
            Regex(""""([a-z][a-z0-9_]+)"""").findAll(call.value).forEach { named += it.groupValues[1] }
        }
        assertEquals("texts nothing reads", emptyList<String>(), (english.keys - named).sorted())
    }

    @Test fun everyMessageHasItsText() {
        val keys = messageKeys(source())
        assertTrue("messages", keys.size > 50)
        assertEquals("messages the files do not have", emptyList<String>(), (keys - english.keys).sorted())
    }

    /** A message carries its arguments as text, so its text asks for %N$s only (a %N$d would stop the app). */
    @Test fun messageTextsAskOnlyForText() {
        val keys = messageKeys(source())
        val faults = ArrayList<String>()
        for ((lang, dir) in listOf("en" to "values") + languages.toList()) {
            val texts = if (lang == "en") english else read(dir)
            for (key in keys) {
                val t = texts[key] ?: continue
                for (text in t.plural?.values ?: listOf(t.string!!)) {
                    if (Regex("""%\d+\$[^s]""").containsMatchIn(text)) faults += "$lang $key: $text"
                }
            }
        }
        assertEquals(emptyList<String>(), faults)
    }

    @Test fun appNameInEveryLanguageOfBothEditions() {
        for (edition in listOf("standard", "lab")) {
            for ((lang, dir) in languages) {
                val f = File("src/$edition/res/$dir/strings_name.xml")
                assertTrue("$edition $lang: app name", f.exists() && "app_name" in f.readText())
            }
        }
    }

    @Test fun appLanguageListNamesTheTen() {
        val xml = File("src/main/res/xml/locales_config.xml").readText()
        val names = Regex("""android:name="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("en", "pt-BR", "es", "fr", "de", "pl", "ja", "ko", "zh-Hans", "zh-Hant"), names)
    }
}
