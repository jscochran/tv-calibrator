package tvcal.android

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import tvcal.android.storage.Brand
import tvcal.android.storage.GamutCheck
import tvcal.android.storage.MenuAnswer
import tvcal.android.storage.MenuLanguage
import tvcal.android.storage.MenuLanguage.ENGLISH
import tvcal.android.storage.MenuLanguage.LOCAL
import tvcal.android.storage.TVRecord
import tvcal.android.storage.label
import tvcal.kit.ColourMenu
import tvcal.kit.SignalMode

/** How a TV's menus are named (AppText.menuNames), and lines that join several names (AppText.joinNames). */
class MenuNamesTest {
    private val languages = listOf("values-de", "values-es", "values-fr", "values-ja", "values-ko", "values-pl",
        "values-pt-rBR", "values-b+zh+Hans", "values-b+zh+Hant")

    private fun inLanguage(folder: String?, block: () -> Unit) {
        EnglishTexts.language = folder
        try { block() } finally { EnglishTexts.language = null }
    }

    private fun <T> valueIn(folder: String?, block: () -> T): T {
        EnglishTexts.language = folder
        try { return block() } finally { EnglishTexts.language = null }
    }

    @After fun english() { EnglishTexts.language = null }

    @Test fun theFormIsTheAnswerAndATVNotAskedGetsTheLanguage() = inLanguage("values-pt-rBR") {
        assertFalse(AppText.inEnglish())
        assertEquals(LOCAL, AppText.menuNames(LOCAL))
        assertEquals(ENGLISH, AppText.menuNames(ENGLISH))
        assertEquals(LOCAL, AppText.menuNames(null as MenuLanguage?))
        assertEquals(ENGLISH, AppText.menuNames(TVRecord(name = "x", menuAnswer = MenuAnswer.of(ENGLISH))))
        assertEquals(LOCAL, AppText.menuNames(TVRecord(name = "x")))
        assertEquals(
            "Imagem › Configurações avançadas › Cor › Balanço de branco (Picture › Advanced Settings › Colour › White Balance); ajuste para 2 pontos (2 Point)",
            Brand.LG.whiteBalancePath(LOCAL),
        )
        assertEquals("Picture › Advanced Settings › Colour › White Balance (ajuste para 2 Point)", Brand.LG.whiteBalancePath(ENGLISH))
        assertEquals("Ganho (Gain)", Brand.SAMSUNG.gainName(LOCAL))
        assertEquals("Gain", Brand.SAMSUNG.gainName(ENGLISH))
    }

    @Test fun withTheTextsInEnglishThereIsOneForm() = inLanguage(null) {
        assertTrue(AppText.inEnglish())
        for (answer in listOf(LOCAL, ENGLISH, null)) assertEquals(ENGLISH, AppText.menuNames(answer))
        assertEquals("Picture › Expert Settings › White Balance (2 Point)", Brand.SAMSUNG.whiteBalancePath(AppText.menuNames(LOCAL)))
        // and a NAME_in_language read in English is the English form
        assertEquals("Picture › Expert Settings › White Balance (2 Point)", Brand.SAMSUNG.whiteBalancePath(LOCAL))
    }

    /** "TV menu: …" on the colour step: the colour menu's path and the control in it, one pair of parentheses. */
    private fun colourLine(b: Brand, names: MenuLanguage) =
        AppText.joinNames(names, " › ", b.colourMenuPathName(names), AppText.makerColour(names, "RED")!!)

    private fun multipointPath(b: Brand, names: MenuLanguage) =
        AppText.joinNames(names, R.string.tvmenu_multipoint_path, b.whiteBalanceMenu(names))

    private fun pairs(t: String) = t.count { it == '(' || it == '（' }

    @Test fun aLineOfNamesClosesWithOnePairOfParentheses() {
        inLanguage("values-pt-rBR") {
            val lg = colourLine(Brand.LG, LOCAL)
            val samsung = colourLine(Brand.SAMSUNG, LOCAL)
            assertEquals("Imagem › Configurações avançadas › Cor › Sistema de gerenciamento de cor › Vermelho (Picture › Advanced Settings › Colour › Colour Management System › Red)", lg)
            assertEquals("Imagem › Configurações especializadas › Configurações de espaço de cores › Personalizado › Vermelho (Picture › Expert Settings › Color Space Settings › Custom › Red)", samsung)
            assertEquals("Imagem › Configurações avançadas › Cor › Balanço de branco › 10 ou 20 pontos (Picture › Advanced Settings › Colour › White Balance › 10 or 20 Point)", multipointPath(Brand.LG, LOCAL))
            assertEquals("Tonalidade / Saturação / Luminância (Tint / Saturation / Luminance)", Brand.LG.cmsMenuLabel(LOCAL))
            assertEquals("Matiz / Saturação / Luminância (Hue / Saturation / Luminance)", Brand.SAMSUNG.cmsMenuLabel(LOCAL))
            for (t in listOf(lg, samsung, multipointPath(Brand.LG, LOCAL), Brand.LG.cmsMenuLabel(LOCAL))) assertEquals(t, 1, pairs(t))
            // in English, the line the app has always shown
            assertEquals("Picture › Advanced Settings › Colour › Colour Management System › Red", colourLine(Brand.LG, ENGLISH))
            assertEquals("Picture › Advanced Settings › Colour › White Balance › 10 ou 20 Point", multipointPath(Brand.LG, ENGLISH))
            assertEquals("Tint / Saturation / Luminance", Brand.LG.cmsMenuLabel(ENGLISH))
        }
        inLanguage("values-ja") {
            val lg = colourLine(Brand.LG, LOCAL)
            val samsung = colourLine(Brand.SAMSUNG, LOCAL)
            assertEquals("画質 › 詳細設定 › 色 › カラーマネジメントシステム › 赤（Picture › Advanced Settings › Colour › Colour Management System › Red）", lg)
            assertEquals("画質 › エキスパート設定 › 色空間設定 › カスタム › 赤（Picture › Expert Settings › Color Space Settings › Custom › Red）", samsung)
            assertEquals("色合い / 彩度 / 輝度（Tint / Saturation / Luminance）", Brand.LG.cmsMenuLabel(LOCAL))
            for (t in listOf(lg, samsung, multipointPath(Brand.LG, LOCAL), Brand.LG.cmsMenuLabel(LOCAL))) assertEquals(t, 1, pairs(t))
        }
    }

    /**
     * Every brand, signal and language, in both forms: every name is there in both (no missing NAME_in_language), and a
     * joined line is the names in the language, then their English form in one pair of parentheses; the one maker
     * whose names are in whole sentences (OTHER) keeps each name's own English, as the sentence has it.
     */
    @Test fun everyBrandInEveryLanguageAndBothForms() {
        // a joined line's English half is the English text's own words (not the language's "ou" or "Taste" that the form E
        // sentences hold); where the given text leaves out a parenthesis of the English ("Advanced (or Expert) settings" is
        // "Advanced or Expert settings" inside the one pair), its words are the English ones without it
        fun flat(t: String) = t.replace("(", "").replace(")", "")
        val englishLines = Brand.entries.associateWith { b ->
            valueIn(null) { Triple(flat(colourLine(b, ENGLISH)), flat(b.cmsMenuLabel(ENGLISH)), flat(multipointPath(b, ENGLISH))) }
        }
        for (folder in languages) inLanguage(folder) {
            for (b in Brand.entries) {
                for (names in MenuLanguage.entries) {
                    for (m in SignalMode.entries) {
                        b.setup(m, names).forEach { assertTrue("$folder $b $m", it.isNotBlank()) }
                        assertTrue(b.pictureMode(m, names).isNotBlank())
                    }
                    for (t in listOf(b.whiteBalancePath(names), b.colourMenuPath(names), b.gamutSetting(names), b.gainName(names),
                                     b.offsetName(names), ColourMenu.HSL.label(names), ColourMenu.RGB_SLIDERS.label(names))) {
                        assertTrue("$folder $b $names", t.isNotBlank())
                    }
                    assertEquals(3, b.cmsNames(names).let { listOf(it.hue, it.saturation, it.brightness) }.count { it.isNotBlank() })
                }
                if (b == Brand.OTHER) {
                    // its menus are named in sentences with each name's English inside: joined as they are shown
                    assertEquals(AppText.name(LOCAL, R.string.tvmenu_multipoint_path).replace("%1\$s", b.whiteBalanceMenu(LOCAL).shown), multipointPath(b, LOCAL))
                    assertEquals(b.colourMenuPathName(LOCAL).shown + " › " + AppText.makerColour(LOCAL, "RED")!!.shown, colourLine(b, LOCAL))
                }
                val lines = listOf(colourLine(b, LOCAL) to englishLines.getValue(b).first, b.cmsMenuLabel(LOCAL) to englishLines.getValue(b).second) +
                    if (b == Brand.OTHER) emptyList() else listOf(multipointPath(b, LOCAL) to englishLines.getValue(b).third)
                for ((local, english) in lines) {
                    if (b == Brand.OTHER && local == colourLine(b, LOCAL)) continue
                    if (local == english) continue
                    val close = local.last()
                    val open = if (close == '）') '（' else '('
                    assertTrue("$folder $b: \"$local\" ends with the English form \"$english\"", local.endsWith("$open$english$close"))
                    val before = local.removeSuffix("$open$english$close")
                    assertFalse("$folder $b: \"$before\" holds parentheses of its own", before.any { it in "()（）" })
                }
            }
        }
    }

    /** The multipoint list is inside the white balance menu: its path leaves out the hint to pick 2 Point. */
    @Test fun theMultipointPathLeavesOutThe2PointStep() {
        inLanguage(null) {
            assertEquals("Picture › Advanced Settings › Colour › White Balance › 10 or 20 Point", multipointPath(Brand.LG, ENGLISH))
            assertEquals("Picture › Expert Settings › White Balance › 10 or 20 Point", multipointPath(Brand.SAMSUNG, ENGLISH))
            assertEquals("Picture › Advanced Settings › White Balance › 10 or 20 Point", multipointPath(Brand.PANASONIC, ENGLISH))
            for (b in Brand.entries - setOf(Brand.LG, Brand.SAMSUNG, Brand.PANASONIC)) {
                assertEquals(b.name, b.whiteBalancePath(ENGLISH), b.whiteBalanceMenu(ENGLISH).english)
            }
        }
        inLanguage("values-pt-rBR") {
            assertEquals(
                "Imagem › Configurações especializadas › Balanço de branco › 10 ou 20 pontos (Picture › Expert Settings › White Balance › 10 or 20 Point)",
                multipointPath(Brand.SAMSUNG, LOCAL),
            )
            assertEquals(
                "Imagem › Configurações avançadas › Balanço de branco › 10 ou 20 pontos (Picture › Advanced Settings › White Balance › 10 or 20 Point)",
                multipointPath(Brand.PANASONIC, LOCAL),
            )
        }
    }

    /** The last pair of parentheses of a joined line: what is inside them. */
    private fun english(line: String): String {
        val close = line.last()
        val open = if (close == '）') '（' else '('
        return line.substring(line.lastIndexOf(open) + 1, line.length - 1)
    }

    /**
     * The English half of a joined line is English: the English text's own words ("… › 10 or 20 Point"), never the
     * language's "ou", "oder" or "または", which the form in the English as a language's sentence has.
     */
    @Test fun theEnglishHalfOfAJoinedLineIsEnglish() {
        for ((folder, word) in listOf("values-pt-rBR" to " ou ", "values-ja" to "または", "values-de" to " oder ", "values-es" to " o ",
                                      "values-fr" to " ou ", "values-pl" to " lub ", "values-ko" to "또는",
                                      "values-b+zh+Hans" to "或", "values-b+zh+Hant" to "或")) {
            for (b in listOf(Brand.LG, Brand.SAMSUNG, Brand.PANASONIC)) {
                val inEnglish = valueIn(null) { multipointPath(b, ENGLISH) to colourLine(b, ENGLISH) }
                inLanguage(folder) {
                    val multipoint = english(multipointPath(b, LOCAL))
                    assertEquals("$folder $b", inEnglish.first, multipoint)
                    assertFalse("$folder $b: \"$multipoint\" has the language's own \"$word\"", word in multipoint)
                    assertEquals("$folder $b", inEnglish.second, english(colourLine(b, LOCAL)))
                }
            }
        }
        inLanguage("values-pt-rBR") {
            assertEquals(
                "Imagem › Configurações especializadas › Balanço de branco › 10 ou 20 pontos (Picture › Expert Settings › White Balance › 10 or 20 Point)",
                multipointPath(Brand.SAMSUNG, LOCAL),
            )
            assertEquals(
                "Imagem › Configurações avançadas › Cor › Balanço de branco › 10 ou 20 pontos (Picture › Advanced Settings › Colour › White Balance › 10 or 20 Point)",
                multipointPath(Brand.LG, LOCAL),
            )
        }
        inLanguage("values-ja") {
            assertEquals(
                "画質 › エキスパート設定 › ホワイトバランス › 10ポイントまたは20ポイント（Picture › Expert Settings › White Balance › 10 or 20 Point）",
                multipointPath(Brand.SAMSUNG, LOCAL),
            )
            assertEquals(
                "画質 › 詳細設定 › 色 › ホワイトバランス › 10ポイントまたは20ポイント（Picture › Advanced Settings › Colour › White Balance › 10 or 20 Point）",
                multipointPath(Brand.LG, LOCAL),
            )
        }
    }

    /** The six colours the TV's menus name, in the form the answer asks for: Red, Green and Blue are the slider names, the others are given words. */
    @Test fun theSixColourNamesAreInTheChosenForm() {
        val ids = listOf("RED", "GREEN", "BLUE", "CYAN", "MAGENTA", "YELLOW")
        val english = listOf("Red", "Green", "Blue", "Cyan", "Magenta", "Yellow")
        val local = mapOf(
            "values-pt-rBR" to listOf("Vermelho (Red)", "Verde (Green)", "Azul (Blue)", "Ciano (Cyan)", "Magenta", "Amarelo (Yellow)"),
            "values-ko" to listOf("빨강(Red)", "녹색(Green)", "파랑(Blue)", "청록(Cyan)", "자홍(Magenta)", "노랑(Yellow)"),
            "values-ja" to listOf("赤（Red）", "緑（Green）", "青（Blue）", "シアン（Cyan）", "マゼンタ（Magenta）", "黄（Yellow）"),
        )
        for ((folder, words) in local) inLanguage(folder) {
            assertEquals(folder, words, ids.map { AppText.makerColour(LOCAL, it)!!.shown })
            assertEquals(folder, english, ids.map { AppText.makerColour(ENGLISH, it)!!.shown })
        }
        for (folder in languages) inLanguage(folder) {
            for ((i, id) in ids.withIndex()) {
                val shown = AppText.makerColour(LOCAL, id)!!.shown
                assertTrue("$folder $id: \"$shown\"", shown == english[i] || shown.endsWith("(${english[i]})") || shown.endsWith("（${english[i]}）"))
            }
        }
        inLanguage(null) { for ((i, id) in ids.withIndex()) assertEquals(english[i], AppText.makerColour(LOCAL, id)!!.shown) }
        inLanguage("values-pt-rBR") { assertEquals(null, AppText.makerColour(LOCAL, "ORANGE")) }
    }

    /** LG's Korean guide writes Green as 녹색: no Korean name of the TV says it as 초록. */
    @Test fun koreanGreenIsAsLGWritesIt() {
        val text = File("src/main/res/values-ko/strings_tvnames.xml").readText()
        assertTrue("초록 in the names", "초록" !in text)
        assertEquals(7, "녹색".toRegex().findAll(text).count())
    }

    /** The colour chart says one colour aloud: the TV's word in the TV's form, or the app's own word where there is no TV. */
    @Test fun theChartSpeaksTheTVsWordOnlyWhereThereIsATV() {
        val p = tvcal.kit.Point2(0.2, 0.4)
        val cyan = listOf(tvcal.android.ui.components.GamutChart.Dot(id = "CYAN", uv = p, target = p, de = 1.0))
        inLanguage("values-pt-rBR") {
            assertEquals("Gráfico de cores: Ciano está no alvo", tvcal.android.ui.components.gamutSummary(cyan, null))
            assertEquals("Gráfico de cores: Ciano (Cyan) está no alvo", tvcal.android.ui.components.gamutSummary(cyan, LOCAL))
            assertEquals("Gráfico de cores: Cyan está no alvo", tvcal.android.ui.components.gamutSummary(cyan, ENGLISH))
        }
        inLanguage(null) { assertEquals("Colour chart: Cyan is on target", tvcal.android.ui.components.gamutSummary(cyan, null)) }
    }

    /** A colour's name and a control's name, joined by the code, read as one name with one pair of parentheses. */
    @Test fun aColourAndAControlAreOneNameWithOnePair() {
        for (folder in languages) inLanguage(folder) {
            for (b in listOf(Brand.LG, Brand.SAMSUNG, Brand.SONY, Brand.VIZIO)) for (id in listOf("RED", "GREEN", "BLUE", "CYAN", "MAGENTA", "YELLOW")) for (c in 0..2) {
                val t = b.colourControlName(LOCAL, AppText.makerColour(LOCAL, id)!!, c)
                assertTrue("$folder $b $id $c: \"$t\"", pairs(t) <= 1)
            }
        }
        inLanguage("values-pt-rBR") {
            assertEquals("Ciano Tonalidade (Cyan Tint)", Brand.LG.colourControlName(LOCAL, AppText.makerColour(LOCAL, "CYAN")!!, 0))
            assertEquals("Amarelo Luminância (Yellow Luminance)", Brand.LG.colourControlName(LOCAL, AppText.makerColour(LOCAL, "YELLOW")!!, 2))
            assertEquals("Cyan Tint", Brand.LG.colourControlName(ENGLISH, AppText.makerColour(ENGLISH, "CYAN")!!, 0))
        }
        inLanguage("values-ja") { assertEquals("シアン 色合い（Cyan Tint）", Brand.LG.colourControlName(LOCAL, AppText.makerColour(LOCAL, "CYAN")!!, 0)) }
    }

    /** The app's own Korean word for green is LG's 녹색 where it is shown with a TV's name on one screen. */
    @Test fun koreanGreenIsOneWordOnTheColourStep() {
        for (f in listOf("strings_kit.xml" to listOf("colour_green", "in_text_green"), "strings_app.xml" to listOf("chip_green", "mix_green", "patch_green"))) {
            val text = File("src/main/res/values-ko/${f.first}").readText()
            for (k in f.second) assertTrue(k, Regex("""name="$k">녹색</string>""").containsMatchIn(text))
        }
    }

    /** Sony's name for its picture setting reads "Live Color" in the Portuguese form, in both texts that hold it (input-9/pt-BR/names.tsv). */
    @Test fun sonyLiveColorIsOneSpellingInPortuguese() {
        val text = File("src/main/res/values-pt-rBR/strings_tvnames.xml").readText()
        for (k in listOf("tvmenu_light_sensor_live_colour_advanced_in_language", "tvmenu_live_colour_off_in_language")) {
            val t = Regex("""name="$k">([^<]*)<""").find(text)!!.groupValues[1]
            assertTrue(t, "Live Color" in t && !Regex("Live [Cc]olour").containsMatchIn(t))
        }
    }

    @Test fun theColourNoteNamesTheSettingInTheForm() = inLanguage("values-pt-rBR") {
        val r = tvcal.kit.Report(colours = listOf("RED", "GREEN").map {
            tvcal.kit.ColourResult(name = it, xyz = tvcal.kit.Vec3(0.0, 0.0, 0.0), target = tvcal.kit.Vec3(0.0, 0.0, 0.0),
                xy = tvcal.kit.Point2(0.3, 0.3), txy = tvcal.kit.Point2(0.3, 0.3), sat = 20.0, hue = 0.0, lum = 0.0, de = 0.0)
        })
        val local = GamutCheck.note(r, SignalMode.SDR, Brand.LG, LOCAL)!!
        val english = GamutCheck.note(r, SignalMode.SDR, Brand.LG, ENGLISH)!!
        assertTrue(local, "Ajustes › Vídeo e Áudio" in local)
        assertTrue(english, "Settings › Video and Audio" in english && "Ajustes ›" !in english)
    }
}
