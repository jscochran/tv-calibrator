package tvcal.android

import java.io.File
import java.util.Locale

/**
 * The English texts for unit tests, which run on a plain JVM with no Android resources: the same
 * resource files the app ships (the xml files of values/ in main, and of the lab flavour when it is there), read
 * once. AppText finds it through META-INF/services in the test resources when it is not attached to an app.
 * A test can read another language's files instead ([language]).
 */
class EnglishTexts : TextSource {
    companion object {
        /**
         * The folder a test reads its texts from, such as "values-pt-rBR"; null for English. A text the folder
         * lacks is the English one, as on a phone. [englishNamed] reads English whatever this is.
         */
        var language: String? = null
    }

    private class Texts(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>)

    private val read = HashMap<String, Texts>()
    private fun texts(folder: String): Texts = read.getOrPut(folder) {
        val strings = HashMap<String, String>()
        val plurals = HashMap<String, Map<String, String>>()
        for (dir in listOf("src/main/res/$folder", "src/lab/res/$folder")) {
            File(dir).listFiles { f -> f.extension == "xml" }?.sortedBy { it.name }?.forEach { read(it.readText(), strings, plurals) }
        }
        Texts(strings, plurals)
    }
    private val english get() = texts("values")
    private val merged = HashMap<String, Texts>()
    private fun current(): Texts = language?.let { l ->
        merged.getOrPut(l) { Texts(english.strings + texts(l).strings, english.plurals + texts(l).plurals) }
    } ?: english
    private val strings: Map<String, String> get() = current().strings
    private val plurals: Map<String, Map<String, String>> get() = current().plurals
    private val names: Map<Int, String> by lazy {
        fun of(kind: String): Map<Int, String> = runCatching {
            Class.forName("tvcal.android.R\$$kind").fields.filter { it.type == Int::class.javaPrimitiveType }
                .associate { it.getInt(null) to it.name }
        }.getOrDefault(emptyMap())
        of("string") + of("plurals")
    }

    private fun read(xml: String, strings: HashMap<String, String>, plurals: HashMap<String, Map<String, String>>) {
        Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).findAll(xml)
            .forEach { strings[it.groupValues[1]] = it.groupValues[2] }
        Regex("""<plurals name="([^"]+)">(.*?)</plurals>""", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { p ->
            plurals[p.groupValues[1]] = Regex("""<item quantity="(\w+)">(.*?)</item>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(p.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2] }
        }
    }

    /** What Android does with a resource's text before it is formatted. */
    private fun unescape(s: String): String = s.replace("\\n", "\n").replace("\\'", "'").replace("\\\"", "\"")
        .replace("\\u0020", " ").replace("\\@", "@").replace("\\?", "?")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    private fun format(raw: String, args: Array<out Any?>): String =
        if (args.isEmpty()) unescape(raw) else String.format(Locale.US, unescape(raw), *args)

    override fun text(id: Int, args: Array<out Any?>): String = named(nameOf(id), args)

    /** A text that is another one ("@string/name"), as Android reads it: that one, in the same language. */
    private fun resolved(texts: Map<String, String>, name: String): String? {
        val raw = texts[name] ?: return null
        return if (raw.startsWith("@string/")) resolved(texts, raw.removePrefix("@string/")) else raw
    }

    override fun named(name: String, args: Array<out Any?>): String =
        format(resolved(strings, name) ?: error("no English text named $name"), args)

    override fun englishNamed(name: String, args: Array<out Any?>): String =
        format(resolved(english.strings, name) ?: error("no English text named $name"), args)

    override fun nameOf(id: Int): String = names[id] ?: error("no resource $id")

    override fun idOf(name: String): Int = ids[name] ?: error("no resource named $name")

    private val ids: Map<String, Int> by lazy { names.entries.associate { (id, name) -> name to id } }

    override fun plural(id: Int, quantity: Int, args: Array<out Any?>): String {
        val name = names[id] ?: error("no resource $id")
        val forms = plurals[name] ?: error("no English plural named $name")
        return format(forms[if (quantity == 1) "one" else "other"] ?: forms.getValue("other"), args)
    }
}
