package tvcal.android.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test
import tvcal.kit.GreyResult
import tvcal.kit.Vec3

/** The Check step's tip: which part of the greyscale is off, said in one of seven sentences. */
class CheckStepTest {
    private fun grey(level: Double) = GreyResult(
        id = "G", level = level, name = "grey", xyz = Vec3(1.0, 1.0, 1.0), Y = 1.0, targetY = 1.0,
        bal = Vec3(1.0, 1.0, 1.0), rgb = Vec3(1.0, 1.0, 1.0), de = 3.0, clipped = false,
    )

    @Test fun eachPartThatIsOffIsNamed() {
        assertEquals("Every grey is on target.", CheckStep.tip(emptyList(), 10))
        assertEquals("Most greys are on target. The dark end could be a little closer.", CheckStep.tip(listOf(grey(0.2)), 10))
        assertEquals(
            "The dark end and the middle greys and the bright end could be closer: redo it below, or fine-tune.",
            CheckStep.tip(listOf(grey(0.2), grey(0.5), grey(0.8)), 4),
        )
    }

    /**
     * A grey whose level is not a number is in none of the three parts. The sentence for the dark end is shown
     * then (the code before named no part: "The  could be a little closer."), and the tip does not fail.
     */
    @Test fun aGreyInNoPartGetsTheFirstSentence() {
        assertEquals("Most greys are on target. The dark end could be a little closer.", CheckStep.tip(listOf(grey(Double.NaN)), 10))
        assertEquals("The dark end could be closer: redo it below, or fine-tune.", CheckStep.tip(listOf(grey(Double.NaN)), 1))
    }
}
