/** Checks how much smaller than they are pictures are decoded. */
package app.vela.launcher.util

import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteImagesTest {

    @Test
    fun forTheScreen() {
        assertEquals(1, RemoteImages.sampleFor(1200, 800, tilePx = 0))
        assertEquals(2, RemoteImages.sampleFor(4000, 3000, tilePx = 0))
    }

    @Test
    fun aTileIsFilledByTheShortSide() {
        assertEquals(4, RemoteImages.sampleFor(1200, 800, tilePx = 194))
        assertEquals("never smaller than the tile", 1, RemoteImages.sampleFor(1200, 300, tilePx = 194))
        assertEquals(1, RemoteImages.sampleFor(100, 100, tilePx = 194))
    }
}
