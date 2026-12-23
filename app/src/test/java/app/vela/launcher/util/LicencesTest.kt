/** Checks that licence texts are unwrapped for a phone without running separate lines together. */
package app.vela.launcher.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicencesTest {

    private val text = """
        A Library
        Copyright 2026 Someone
        It is offered to anyone who would like to use it, on the terms that are
        given below, which take up more than a single line in this small file and
        so are broken to one width by hand.
        ---------------------------------------------------------------------------
        TERMS

        Anyone may use it for any purpose, as long as this text stays with it and
        nobody is misled about who made it.
    """.trimIndent()

    @Test
    fun wrappedLinesJoinAndShortOnesStay() {
        val paragraphs = paragraphsOf(text)
        assertEquals(3, paragraphs.size)
        val first = paragraphs[0].lines()
        assertEquals(listOf("A Library", "Copyright 2026 Someone"), first.take(2))
        assertEquals(3, first.size)
        assertTrue(first[2].endsWith("in this small file and so are broken to one width by hand."))
    }

    @Test
    fun emptyLinesAndRulesSeparateParagraphs() {
        assertEquals("TERMS", paragraphsOf(text)[1])
        assertEquals(1, paragraphsOf(text)[2].lines().size)
    }

    @Test
    fun nothingGivesNothing() {
        assertTrue(paragraphsOf("").isEmpty())
    }
}
