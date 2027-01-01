package tvcal.android.storage

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import tvcal.android.ui.screens.asksMenuLanguage

/** The answer to "Is your TV menu in your language or in English?" in tv.json (TVRecord.menuLanguage). */
class MenuLanguageTests {
    private fun parse(text: String) = StoreJson.parseToJsonElement(text)
    private fun load(text: String) = StoreDecoding.tvRecord(parse(text))
    private fun saved(tv: TVRecord) = parse(encodeSorted(TVRecord.serializer(), tv)).jsonObject

    /** A TV saved before the question, by this app or the iPhone app. */
    private val before = """{"brand": "lg", "colourMenu": "hsl", "colourMenuKnown": true, "created": "2026-01-01T00:00:00Z",
        "id": "0A1B2C3D-0000-4000-8000-000000000002", "isDemo": false, "multipoint": 20, "multipointKnown": true,
        "name": "Living room", "panel": "woled"}"""

    private fun answered(value: String) = before.replace("\"multipoint\": 20", "\"menuLanguage\": $value, \"multipoint\": 20")

    @Test fun aTVFromBeforeTheQuestionLoadsAndSavesAsItWas() {
        val tv = load(before)
        assertNotNull(tv)
        assertEquals("Living room", tv!!.name)
        assertEquals(parse(before).jsonObject, saved(tv))
        assertEquals(parse(before).jsonObject, saved(StoreJson.decodeFromString(TVRecord.serializer(), before)))
    }

    @Test fun theAnswerIsKept() {
        for (answer in listOf("local", "english")) {
            assertEquals(answer, saved(load(answered("\"$answer\""))!!)["menuLanguage"]?.jsonPrimitive?.content)
            val plain = StoreJson.decodeFromString(TVRecord.serializer(), answered("\"$answer\""))
            assertEquals(answer, saved(plain)["menuLanguage"]?.jsonPrimitive?.content)
        }
    }

    /** A newer app's answer is not ours to delete: it stays in the file as it was read, through a save. */
    @Test fun anAnswerThisVersionDoesNotKnowIsKeptAsItWasRead() {
        for (value in listOf("\"later\"", "3", "[]", "{\"language\": \"de\"}", "true")) {
            val tv = load(answered(value))
            assertNotNull(value, tv)
            assertNull("$value is no answer this version knows", tv!!.menuLanguage)
            assertEquals(value, parse(value), saved(tv)["menuLanguage"])
            val plain = StoreJson.decodeFromString(TVRecord.serializer(), answered(value))
            assertEquals(value, parse(value), saved(plain)["menuLanguage"])
            // saved again by the app with no choice made, and read again: still there
            val again = load(encodeSorted(TVRecord.serializer(), tv.copy(menuAnswer = menuAnswerAfter(tv.menuAnswer, null))))
            assertEquals(value, parse(value), saved(again!!)["menuLanguage"])
        }
        assertNull("JSON null is no answer", saved(load(answered("null"))!!)["menuLanguage"])
    }

    @Test fun aChoiceReplacesWhatTheFileHadAndNoChoiceKeepsIt() {
        val unknown = load(answered("\"later\""))!!.menuAnswer
        assertEquals(unknown, menuAnswerAfter(unknown, null))
        assertEquals(MenuAnswer.of(MenuLanguage.ENGLISH), menuAnswerAfter(unknown, MenuLanguage.ENGLISH))
        assertEquals(MenuAnswer.of(MenuLanguage.LOCAL), menuAnswerAfter(MenuAnswer.of(MenuLanguage.ENGLISH), MenuLanguage.LOCAL))
        assertNull(menuAnswerAfter(null, null))
        assertEquals(MenuLanguage.ENGLISH, MenuAnswer.of(MenuLanguage.ENGLISH).language)
    }

    /** The question is asked of a TV with no answer in the file, when the app is not in English, and only then. */
    @Test fun aTVWithNoAnswerIsAskedWhenTheAppIsNotInEnglish() {
        val none = load(before)
        val local = load(answered("\"local\""))
        val unknown = load(answered("\"later\""))
        assertEquals(true, asksMenuLanguage(null, appInEnglish = false))
        assertEquals(true, asksMenuLanguage(none, appInEnglish = false))
        assertEquals(false, asksMenuLanguage(local, appInEnglish = false))
        assertEquals(false, asksMenuLanguage(unknown, appInEnglish = false))
        for (tv in listOf(null, none, local, unknown)) assertEquals(false, asksMenuLanguage(tv, appInEnglish = true))
        // asked once: after it is answered and saved, the TV has an answer
        val answered = none!!.copy(menuAnswer = menuAnswerAfter(none.menuAnswer, MenuLanguage.LOCAL))
        assertEquals(false, asksMenuLanguage(answered, appInEnglish = false))
        assertEquals(true, asksMenuLanguage(TVRecord(name = "demo", isDemo = true), appInEnglish = false))
    }
}
