package tvcal.android.storage

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tvcal.android.AppText
import tvcal.android.EnglishTexts
import tvcal.android.R
import tvcal.android.camera.CameraColourData
import tvcal.android.camera.ProvisionalProfile
import tvcal.android.measure.Log
import tvcal.android.measure.QuickWhich
import tvcal.kit.Analysis
import tvcal.kit.CameraProfile
import tvcal.kit.CameraSettings
import tvcal.kit.ColourMenu
import tvcal.kit.Measurements
import tvcal.kit.MissedPatch
import tvcal.kit.SignalMode
import tvcal.kit.SimTV
import tvcal.kit.Vec3
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * What the app writes to files (the saved TVs, the log and the export a person shares) is the same in
 * every language of the phone: no text of the app's in the person's language, and no message (its key and
 * the characters around it) in place of a sentence.
 */
class SavedFilesTests {
    @get:Rule val tmp = TemporaryFolder()

    @After fun english() {
        EnglishTexts.language = null
    }

    private val fixed: Instant = Instant.parse("2025-11-25T10:00:00Z")

    /** A phone's own colour data, as the approximate profile is made from it. */
    private fun colourData() = CameraColourData(
        21, null,
        listOf(listOf(0.75, -0.2, -0.08), listOf(-0.5, 1.35, 0.17), listOf(-0.1, 0.25, 0.55)), null,
        null, null, null, null, 25.0, 1.8, 256.0, 4095.0,
        CameraSettings(iso = 25.0, format = "4080x3060 GBRG", lens = "Back camera 0", aperture = null),
    )

    private fun approximate(): CameraProfile = ProvisionalProfile.build(colourData(), "samsung/e2q", "SM-S926U1")!!

    private fun exportedProfileName(dir: String): String {
        val store = TVStore(File(tmp.root, "$dir/TVs"), now = { fixed })
        val tv = TVRecord(name = "Living room OLED", created = fixed)
        store.save(tv)
        val file = store.export(tv, approximate(), "0.1", "samsung/e2q", File(tmp.root, "$dir/shared"))
        assertNotNull(file)
        val o = StoreJson.parseToJsonElement(file!!.readText()).jsonObject
        return o["profile"]!!.jsonObject["name"]!!.jsonPrimitive.content
    }

    @Test fun theExportNamesTheApproximateProfileInEnglish() {
        assertEquals("SM-S926U1 (approximate: phone's own colour data)", exportedProfileName("en"))
    }

    @Test fun theExportNamesTheApproximateProfileInEnglishWithThePortugueseTexts() {
        EnglishTexts.language = "values-pt-rBR"
        // On the screen the name is in the phone's language...
        assertNotEquals("SM-S926U1 (approximate: phone's own colour data)", AppText.text(approximate().name))
        // ...and in the file a person shares it is the app's English, as before.
        assertEquals("SM-S926U1 (approximate: phone's own colour data)", exportedProfileName("pt"))
    }

    /** A store with every optional field filled, a failed measurement, the log of a check and an export. */
    private fun fill(dir: String, name: String): Map<String, ByteArray> {
        val root = File(tmp.root, "$dir/TVs")
        val out = File(tmp.root, "$dir/shared")
        val store = TVStore(root, now = { fixed })
        val tv = TVRecord(
            id = UUID.fromString("0A1B2C3D-4E5F-4061-8293-A4B5C6D7E8F9"), name = name, brand = Brand.LG,
            multipoint = Multipoint.TEN, colourMenu = ColourMenu.RGB_SLIDERS, multipointKnown = false,
            colourMenuKnown = false, panel = PanelType.entries.last(), isDemo = true, created = fixed,
        )
        store.save(tv)
        val missed = MissedPatch(name = "20% GREY", readings = listOf(1.5, 2.25), hold = 2.0)
        val meas = Measurements(
            mapOf("W0" to Vec3(95.0, 100.0, 108.0), "G50" to Vec3(20.0, 21.0, 23.0), "RED" to Vec3(41.0, 21.0, 2.0)),
            mapOf("G20" to missed),
        )
        val state = GuideState(
            sessions = listOf(GuidedSession(started = fixed, before = meas, after = meas, finished = fixed)),
            check = meas,
            finder = FinderData(base = meas, nudged = meas, overrides = mapOf("p20" to 25, "_skip" to 0)),
            progress = GuideProgress(
                step = GuideStep.COLOURS, done = listOf(GuideStep.SETUP, GuideStep.BEFORE),
                colours = listOf("RED"), limits = listOf("bright", "fine:p20", "RED"), colour = "GREEN", finePid = "p20",
            ),
        )
        for (mode in SignalMode.entries) store.save(state, tv, mode)
        store.saveSim(SimTV(hdr = false).s, tv, hdr = false)
        store.saveSim(SimTV(hdr = true).s, tv, hdr = true)
        val report = Analysis.analyse(meas, false)
        assertTrue("the check has a warning to write", report.warnings.isNotEmpty())
        store.appendLog(tv, Log.quick(SignalMode.SDR, QuickWhich.CHECK, report).replace(Regex("""\(\d{4}-\d\d-\d\d \d\d:\d\d\)"""), "(time)"))
        assertNotNull(store.export(tv, approximate(), "0.1", "samsung/e2q", out))
        val files = File(tmp.root, dir).walkTopDown().filter { it.isFile }
            .associate { it.relativeTo(File(tmp.root, dir)).path to it.readBytes() }
        assertTrue("files written", files.size >= 8)
        return files
    }

    /** Names of the texts that hold an underscore: never a word of a file, so one in a file is a key. */
    private fun keys(): Set<String> =
        listOf("src/main/res/values", "src/lab/res/values").flatMap { d -> File(d).listFiles().orEmpty().toList() }
            .flatMap { Regex("""<(?:string|plurals) name="([^"]+)"""").findAll(it.readText()).map { m -> m.groupValues[1] } }
            .filter { '_' in it }.toSet().also { assertTrue(it.size > 500) }

    private fun faults(files: Map<String, ByteArray>): List<String> {
        val keys = keys()
        val out = ArrayList<String>()
        for ((path, bytes) in files) {
            val text = String(bytes, Charsets.UTF_8)
            for (c in listOf('\u0001', '\u001F', '\u0004')) if (c in text) out += "$path: U+%04X".format(c.code)
            // JSON writes a control character as an escape: \u0001 is six characters there.
            for (e in listOf("\\u0001", "\\u001f", "\\u0004")) if (text.contains(e, ignoreCase = true)) out += "$path: $e"
            val plain = text.replace(Regex("""\\u[0-9a-fA-F]{4}"""), " ")
            Regex("""[a-z0-9_]+""").findAll(plain).map { it.value }.filter { it in keys }.toSet().forEach { out += "$path: $it" }
        }
        return out
    }

    @Test fun savedAndSharedFilesHoldNoMessage() {
        assertEquals(emptyList<String>(), faults(fill("en", "Living room OLED")))
        EnglishTexts.language = "values-pt-rBR"
        assertEquals(emptyList<String>(), faults(fill("pt", "Living room OLED")))
    }

    @Test fun savedAndSharedFilesAreTheSameInEveryLanguage() {
        val en = fill("en", "Living room OLED")
        EnglishTexts.language = "values-pt-rBR"
        val pt = fill("pt", "Living room OLED")
        assertEquals(en.keys, pt.keys)
        for ((path, bytes) in en) assertEquals(path, String(bytes, Charsets.UTF_8), String(pt.getValue(path), Charsets.UTF_8))
    }

    @Test fun theDemoTVsNameIsTheOneItWasGivenInItsLanguage() {
        EnglishTexts.language = "values-pt-rBR"
        val name = AppText.get(R.string.demo_screen)
        assertEquals("Tela demo", name)
        val files = fill("pt", name)
        assertTrue(String(files.getValue("TVs/0A1B2C3D-4E5F-4061-8293-A4B5C6D7E8F9/tv.json"), Charsets.UTF_8).contains("\"name\": \"Tela demo\""))
        assertTrue(files.keys.any { it.endsWith("Tela demo - TV Calibrator export.json") })
    }
}
