package tvcal.android

import java.io.File

/**
 * Where the app's code reads a text by its resource id (`R.string.name`), and through which call. A text that names
 * something the TV shows has two forms, and only AppText.name, tvName and joinNames choose between them by the TV's
 * answer; the tests that guard that read the code itself, not a table of what it should read.
 */
object SourceReads {
    /**
     * A read of `R.string.[key]` (or `R.plurals`) at [file]:[line]. [call] is the call whose argument list holds it, going
     * out through braces and brackets (a `when` or a lambda in the argument does not hide the call); null when no call holds it.
     * [decl] is the `val` or `fun` it stands in, found by indentation.
     */
    class Read(val file: String, val line: Int, val key: String, val call: String?, val decl: String?, val at: Int = 0) {
        override fun toString() = "$file:$line: R.string.$key" + (call?.let { " in $it(…)" } ?: "") + (decl?.let { " of $it" } ?: "")
    }

    /** The calls that give a text in the form the TV's answer asks for. */
    val formReaders = setOf("AppText.name", "name", "AppText.tvName", "tvName", "AppText.joinNames", "joinNames")

    /**
     * What is not an argument of a form-aware reader and may still hold a two-form key: file#name (the call it is an
     * argument of, else the declaration it stands in) with the reason. A carrier gives ids and each use of it is checked;
     * a local reader is a function that reads each id with a form reader, which its pattern must still find in the file.
     */
    val carriers = mapOf(
        "Brands.kt#whiteBalancePathText" to "a property that gives an id; every use of it is checked",
        "Brands.kt#colourMenuPathText" to "a property that gives an id; every use of it is checked",
        "Brands.kt#cmsNameTexts" to "a property that gives a list of ids; every use of it is checked",
        "LiveSteps.kt#rgbSliders" to "a list of ids; every use of it is checked",
    )
    val localReaders = mapOf(
        "Brands.kt#extras" to Pair(Regex("""fun add\(@StringRes id: Int\) \{ items \+= AppText\.name\(names, id\) \}"""),
            "extras: a local function that reads each id with AppText.name"),
    )

    fun key(r: Read) = "${File(r.file).name}#${r.decl ?: r.call}"

    /** Whether a read chooses the form: it is an argument of a form reader, or it is listed (and the list is checked by the guard). */
    fun choosesTheForm(r: Read) = r.call in formReaders || listed(r)

    /** A carrier holds its ids in a list or as the value of a property; a local reader's ids are arguments of its own `add`. */
    fun listed(r: Read) = (key(r) in carriers && r.call in setOf(null, "listOf")) || (key(r) in localReaders && r.call == "add")

    /** The app's code: both flavours and the standard one. */
    val roots = listOf("src/main/kotlin", "src/lab/kotlin", "src/standard/kotlin")

    /** The app's Kotlin files: the name used in a message (below `src/`), and the text. */
    fun sources(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for (root in roots) {
            for (f in File(root).walkTopDown().filter { it.extension == "kt" }) {
                out += f.path.removePrefix("src/").removePrefix("main/kotlin/tvcal/android/") to f.readText()
            }
        }
        check(out.size > 50) { "the code: ${out.size} files" }
        return out
    }

    /** Every `R.string.x` and `R.plurals.x` in the app's Kotlin code. */
    fun all(): List<Read> = sources().flatMap { (file, text) -> scan(file, text) }

    /** A use of a name that holds ids ([call]: the call it is an argument of; [lambdaReads]: it is the receiver of a `map { … }` whose body reads each id with a form reader). */
    class Use(val file: String, val line: Int, val call: String?, val lambdaReads: Boolean) {
        override fun toString() = "$file:$line" + (call?.let { " in $it(…)" } ?: "")
    }

    /** Where [name] is used in the code (its own declaration left out). */
    fun uses(name: String, sources: List<Pair<String, String>> = sources()): List<Use> {
        val out = ArrayList<Use>()
        for ((file, text) in sources) {
            val code = blank(text)
            for (m in Regex("""\b${Regex.escape(name)}\b""").findAll(code)) {
                val lineStart = code.lastIndexOf('\n', m.range.first) + 1
                val line = code.substring(lineStart, code.indexOf('\n', m.range.first).let { if (it < 0) code.length else it })
                if (Regex("""\b(?:val|var|fun)\s+${Regex.escape(name)}\b""").containsMatchIn(line)) continue
                val after = code.substring(m.range.last + 1)
                val lambda = Regex("""^\s*\.(?:map|mapIndexed|flatMap|forEach)\s*\{""").find(after)?.let { l ->
                    var depth = 0
                    var end = l.range.last
                    for (k in l.range.last until after.length) {
                        if (after[k] == '{') depth++
                        if (after[k] == '}' && --depth == 0) { end = k; break }
                    }
                    val body = after.substring(l.range.last, end)
                    formReaders.any { r -> body.contains("$r(") }
                } ?: false
                out += Use(file, lineOf(text, m.range.first), callee(code, m.range.first), lambda)
            }
        }
        return out
    }

    fun scan(file: String, source: String): List<Read> {
        val code = blank(source)
        val out = ArrayList<Read>()
        for (m in Regex("""\bR\.(?:string|plurals)\.([A-Za-z0-9_]+)""").findAll(code)) {
            out += Read(file, lineOf(source, m.range.first), m.groupValues[1], callee(code, m.range.first), declaration(code, m.range.first), m.range.first)
        }
        return out
    }

    /** A form reader called with a form written at the call (`AppText.name(MenuLanguage.ENGLISH, …)`, also as `names = …`): the line and the call. */
    class Fixed(val file: String, val line: Int, val call: String) {
        override fun toString() = "$file:$line: $call"
    }

    private val fixedForm = Regex("""\b(?:AppText\.)?(?:name|tvName|joinNames)\s*\(\s*(?:names\s*=\s*)?(?:MenuLanguage\.)?(?:ENGLISH|LOCAL)\b[^\n]*""")

    fun fixedForms(file: String, source: String): List<Fixed> =
        fixedForm.findAll(blank(source)).map { Fixed(file, lineOf(source, it.range.first), it.value.trim().take(90)) }.toList()

    fun lineOf(source: String, at: Int) = source.substring(0, at).count { it == '\n' } + 1

    private val declarationLine =
        Regex("""^\s*(?:(?:private|internal|public|override|inline)\s+)*(?:@get:\w+\s+)?(?:val|var|fun)\s+(?:<[^>]*>\s*)?(?:[A-Za-z0-9_.]+\.)?([A-Za-z0-9_]+)""")

    /** The `val` or `fun` an occurrence at [at] is in: the one on its own line, or the nearest above it that is indented less. */
    fun declaration(code: String, at: Int): String? {
        val lines = code.substring(0, at).split("\n")
        val line = code.substring(code.lastIndexOf('\n', at - 1) + 1, code.indexOf('\n', at).let { if (it < 0) code.length else it })
        declarationLine.find(line)?.let { return it.groupValues[1] }
        var indent = line.length - line.trimStart().length
        for (i in lines.size - 2 downTo 0) {
            val l = lines[i]
            if (l.isBlank()) continue
            val ind = l.length - l.trimStart().length
            if (ind < indent) {
                declarationLine.find(l)?.let { return it.groupValues[1] }
                indent = ind
            }
        }
        return null
    }

    /** The call whose argument list holds [at]: the name before the nearest "(" that is still open there. */
    fun callee(code: String, at: Int): String? {
        var depth = 0
        var i = at - 1
        while (i >= 0) {
            when (code[i]) {
                ')', ']', '}' -> depth++
                '(' -> if (depth == 0) {
                    var j = i
                    while (j > 0 && (code[j - 1].isLetterOrDigit() || code[j - 1] == '_' || code[j - 1] == '.')) j--
                    return code.substring(j, i).ifEmpty { null }
                } else depth--
                '[', '{' -> if (depth > 0) depth--
            }
            i--
        }
        return null
    }

    /** The code with its comments, string literals and character literals replaced by spaces (line breaks kept). */
    fun blank(s: String): String {
        val b = StringBuilder(s)
        var i = 0
        fun clear(from: Int, to: Int) { for (k in from until minOf(to, b.length)) if (b[k] != '\n') b.setCharAt(k, ' ') }
        while (i < s.length) {
            when {
                s.startsWith("//", i) -> { val e = s.indexOf('\n', i).let { if (it < 0) s.length else it }; clear(i, e); i = e }
                s.startsWith("/*", i) -> { val e = s.indexOf("*/", i + 2).let { if (it < 0) s.length else it + 2 }; clear(i, e); i = e }
                s.startsWith("\"\"\"", i) -> { val e = s.indexOf("\"\"\"", i + 3).let { if (it < 0) s.length else it + 3 }; clear(i, e); i = e }
                s[i] == '"' -> {
                    var e = i + 1
                    while (e < s.length && s[e] != '"') { if (s[e] == '\\') e++; e++ }
                    clear(i, e + 1); i = e + 1
                }
                s[i] == '\'' -> {
                    var e = i + 1
                    while (e < s.length && s[e] != '\'') { if (s[e] == '\\') e++; e++ }
                    clear(i, e + 1); i = e + 1
                }
                else -> i++
            }
        }
        return b.toString()
    }
}
