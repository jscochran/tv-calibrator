package tvcal.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A text that names something the TV shows has two forms (X and X_in_language), and the TV's answer chooses. A read that
 * does not choose gives X whatever the answer is: one page then shows two names for one menu.
 *
 * What this checks, in the app's code (src/main, src/lab, src/standard):
 * - every occurrence of a key with two forms is an argument of AppText.name, tvName or joinNames (through the braces of a
 *   `when` or a lambda), or is on the list in SourceReads with its reason; anything else fails with file and line, whatever
 *   its shape (a `when`, a variable, a function reference handed to AppText.get included);
 * - every use of a listed carrier of ids is an argument of a form reader or is read by one in a `map { }`;
 * - no form reader is called with a form written at the call (`AppText.name(MenuLanguage.ENGLISH, …)`, also `names = …`).
 *
 * What it leaves:
 * - code inside a string template (the literal is blanked whole);
 * - a qualifier split over lines (`R.\nstring.x`) and an import alias (`import …R.string as S`);
 * - anything inside a form reader's own parentheses (`AppText.name(names, id, R.string.x.let { AppText.get(it) })`);
 * - a form that reaches a form reader through a variable (`val f = MenuLanguage.ENGLISH; AppText.name(f, …)`);
 * - a name made from text (getIdentifier), and any source set other than the three above.
 */
class TwoFormReadsTest {
    /** The names that have a second form: the English resource files say which. */
    private val twoForm: Set<String> by lazy {
        val xml = File("src/main/res/values/strings_tvnames.xml").readText()
        Regex("""name="([a-z0-9_]+)_in_language"""").findAll(xml).map { it.groupValues[1] }.toSet()
    }

    private fun key(r: SourceReads.Read) = SourceReads.key(r)

    @Test fun everyOccurrenceOfATwoFormKeyIsAFormReaderOrListed() {
        assertTrue("names with two forms: ${twoForm.size}", twoForm.size >= 100)
        val reads = SourceReads.all().filter { it.key in twoForm }
        assertTrue("reads of them: ${reads.size}", reads.size > 100)
        val sources = SourceReads.sources().toMap()
        val faults = ArrayList<String>()
        for (r in reads) {
            if (r.call in SourceReads.formReaders) continue
            val k = key(r)
            val local = SourceReads.localReaders[k]
            when {
                !SourceReads.listed(r) -> faults += "$r: neither an argument of AppText.name, tvName or joinNames nor listed in SourceReads; it gives the English form whatever the TV's answer is"
                local != null -> if (!local.first.containsMatchIn(SourceReads.blank(sources.getValue(r.file)))) faults += "$r: ${local.second} is no longer so"
                else -> {}
            }
        }
        assertEquals(emptyList<String>(), faults)
    }

    @Test fun everyUseOfAListedCarrierIsAFormReader() {
        val sources = SourceReads.sources()
        val faults = ArrayList<String>()
        for (k in SourceReads.carriers.keys) {
            val name = k.substringAfter('#')
            val uses = SourceReads.uses(name, sources)
            assertTrue("$k: its uses: ${uses.size}", uses.isNotEmpty())
            for (u in uses) if (u.call !in SourceReads.formReaders && !u.lambdaReads) faults += "$u: a use of $k that is neither an argument of a form reader nor read by one in a map { }"
        }
        assertEquals(emptyList<String>(), faults)
    }

    @Test fun noFormReaderIsCalledWithAFormWrittenAtTheCall() {
        val faults = SourceReads.sources().flatMap { (file, text) -> SourceReads.fixedForms(file, text) }
        assertEquals(emptyList<String>(), faults.map { "$it: a form reader with a fixed form shows that form whatever the TV's answer is" })
    }

    @Test fun theFixedFormScanSeesTheShapesItNames() {
        val code = """
            fun a() = AppText.name(MenuLanguage.ENGLISH, R.string.x)
            fun b() = AppText.tvName(names = MenuLanguage.LOCAL, id = R.string.x)
            fun c() = AppText.joinNames(ENGLISH, " › ", p)
            fun d(names: M) = AppText.name(names, R.string.x)
            fun e() = WhiteBalanceArt(20, MenuLanguage.ENGLISH, m)
            // AppText.name(MenuLanguage.ENGLISH, R.string.x)
        """.trimIndent()
        assertEquals(listOf(1, 2, 3), SourceReads.fixedForms("x.kt", code).map { it.line })
    }

    @Test fun theListHoldsOnlyWhatTheCodeHas() {
        val reads = SourceReads.all().filter { it.key in twoForm }
        val seen = reads.filter { it.call !in SourceReads.formReaders }.map { key(it) }.toSet()
        assertEquals("listed and not found", emptyList<String>(), (SourceReads.carriers.keys + SourceReads.localReaders.keys - seen).sorted())
    }

    @Test fun theScanSeesAReadAndTheCallItIsAnArgumentOf() {
        val code = """
            package x
            // AppText.get(R.string.in_a_comment)
            val s = "AppText.get(R.string.in_a_string)"
            fun f() = AppText.get(R.string.plain)
            fun g(names: M) = AppText.name(names, if (a) R.string.one else R.string.two)
            fun h(names: M) = AppText.get(R.string.with_args, AppText.name(names, R.string.inner))
            val l = listOf(R.string.in_list)
            fun k(b: B) = when (b) {
                A -> R.string.in_branch
                else -> AppText.get(R.string.last)
            }
            fun w(names: M) = AppText.name(names, when (b) {
                A -> R.string.through_a_when
                else -> R.string.other_branch
            })
            fun v(b: B) = AppText.get(when (b) { A -> R.string.get_of_when })
        """.trimIndent()
        val reads = SourceReads.scan("x.kt", code).associate { it.key to it.call }
        assertEquals(
            mapOf("plain" to "AppText.get", "one" to "AppText.name", "two" to "AppText.name", "with_args" to "AppText.get",
                  "inner" to "AppText.name", "in_list" to "listOf", "in_branch" to null, "last" to "AppText.get",
                  "through_a_when" to "AppText.name", "other_branch" to "AppText.name", "get_of_when" to "AppText.get"),
            reads,
        )
        assertEquals(4, SourceReads.scan("x.kt", code).first { it.key == "plain" }.line)
        val d = SourceReads.scan("x.kt", code).associate { it.key to it.decl }
        assertEquals("k", d["in_branch"])
        assertEquals("l", d["in_list"])
    }

    /** The reader's three changes to Brands.kt: each is found by the rule, which the old "known bad call" rule did not see. */
    @Test fun theThreePatternsTheOldRuleMissedAreFound() {
        val patterns = mapOf(
            "a when as the argument" to "fun offsetName(names: M): String = AppText.get(when (this) { SONY -> R.string.a else -> R.string.b })",
            "an id held in a variable" to "fun whiteBalancePath(names: M): String = AppText.get(whiteBalancePathText)",
            "a function reference" to "fun cmsNames(names: M) = cmsNameTexts.map(AppText::get)",
        )
        val sources = listOf("Brands.kt" to """
            private val whiteBalancePathText: Int get() = when (this) { LG -> R.string.c }
            private val cmsNameTexts: List<Int> get() = listOf(R.string.d)
            ${patterns.values.joinToString("\n")}
        """.trimIndent())
        val twoForm = setOf("a", "b", "c", "d")
        val unlisted = sources.flatMap { SourceReads.scan(it.first, it.second) }.filter { it.key in twoForm && it.call !in SourceReads.formReaders }
        val byCall = unlisted.associate { it.key to it.call }
        assertEquals("AppText.get", byCall["a"])
        assertEquals("AppText.get", byCall["b"])
        val uses = SourceReads.uses("whiteBalancePathText", sources) + SourceReads.uses("cmsNameTexts", sources)
        assertTrue(uses.toString(), uses.size == 2 && uses.all { it.call !in SourceReads.formReaders && !it.lambdaReads })
    }
}
