package tvcal.kit

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The menu tables of a correction round. What the TV's menu shows (its menus, its controls, the colours of its
 * Custom and Color Management menus) is written as the TV writes it, in English, in every language; the
 * app's own words around them are texts of the app.
 */
class ChangeTablesTests {
    private val every = mapOf(
        "offset:R" to 1, "offset:B" to -2, "gain:G" to 3,
        "p20:R:20" to 1, "p20:B:50" to -1,
        "cms:RED:G" to 2, "cms:YELLOW:B" to -1,
        "hsl:CYAN:hue" to 1, "hsl:MAGENTA:sat" to -2, "hsl:BLUE:lum" to 1,
    )

    @Test
    fun testTheTVsOwnWordsStayAsTheTVWritesThem() {
        val menus = ChangeTables.menus(every, points = 20)
        assertEquals(listOf("2pt", "20pt", "cms", "hsl"), menus.map { it.id })
        assertEquals(listOf("White Balance", "White Balance", "Color Space", "Color Management"), menus.map { it.title })
        // Each column and row is a control or a colour as the TV's menu names it: plain text, not a message.
        assertEquals(listOf("Red", "Green", "Blue"), menus[0].columns)
        assertEquals(listOf("Offset", "Gain"), menus[0].rows.map { it.label })
        assertEquals("2 Point", menus[0].subtitle)
        assertEquals(listOf("Red", "Green", "Blue"), menus[1].columns)
        assertEquals("20 Point", menus[1].subtitle)
        assertEquals(listOf("4  (20%)", "10  (50%)"), menus[1].rows.map { it.label })
        assertEquals(listOf("Red", "Green", "Blue"), menus[2].columns)
        assertEquals("Custom", menus[2].subtitle)
        assertEquals(listOf("Red", "Yellow"), menus[2].rows.map { it.label })
        assertEquals(listOf("Hue", "Saturation", "Brightness"), menus[3].columns)
        assertEquals(listOf("Blue", "Cyan", "Magenta"), menus[3].rows.map { it.label })
        // The values, column by column.
        assertEquals(listOf(listOf(1, 0, -2), listOf(0, 3, 0)), menus[0].rows.map { it.values })
        assertEquals(listOf(listOf(0, 0, 1), listOf(1, 0, 0), listOf(0, -2, 0)), menus[3].rows.map { it.values })
    }

    @Test
    fun testTheAppsOwnWordsAreItsTexts() {
        val menus = ChangeTables.menus(every, points = 10)
        // "Multipoint" (a TV with 10 points, whatever its maker calls the menu) and "per colour" are the app's words.
        assertEquals("Multipoint", english(menus[1].subtitle))
        assertEquals(listOf("20%", "50%"), menus[1].rows.map { it.label })
        assertEquals("per colour", english(menus[3].subtitle))
        assertEquals(null, parseMsg(menus[1].columns[0]))
    }
}
