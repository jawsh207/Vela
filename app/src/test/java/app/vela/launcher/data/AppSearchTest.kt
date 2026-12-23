/** Checks which apps a drawer search finds, and which comes first. */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AppSearchTest {

    private fun search(query: String, vararg names: String) = searchByName(names.toList(), query) { it }

    @Test
    fun namesThatStartWithItComeFirstThenWordsThenTheRest() {
        assertEquals(
            listOf("Maps", "Material Files", "Google Maps", "Gmail"),
            search("ma", "Gmail", "Google Maps", "Maps", "Material Files", "Phone"),
        )
    }

    @Test
    fun aLaterWordCountsEvenAfterAMatchInsideOne() {
        assertEquals(listOf("Gamma Mail", "Gmail"), search("ma", "Gmail", "Gamma Mail"))
    }

    @Test
    fun caseAndSpacesAroundItDoNotMatter() {
        assertEquals(listOf("Signal"), search("  SIG ", "Signal", "Clock"))
    }

    @Test
    fun nothingTypedFindsEverythingInOrder() {
        assertEquals(listOf("B", "A"), search(" ", "B", "A"))
    }
}
