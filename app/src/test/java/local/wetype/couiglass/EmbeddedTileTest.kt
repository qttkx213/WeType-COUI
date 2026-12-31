package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbeddedTileTest {
    @Test fun transferButtonPressDoesNotHideTheAdjacentEntry() {
        for (alpha in listOf(1f, .2f, .6f, .98f, 1f)) {
            assertTrue(tileLayerVisible(alpha, layerWidth = 459, frameWidth = 1080))
        }
    }

    @Test fun stillHidesWithTheGridDuringNavigation() {
        assertFalse(tileLayerVisible(.2f, layerWidth = 960, frameWidth = 1080))
        assertFalse(tileLayerVisible(0f, layerWidth = 459, frameWidth = 1080))
        assertTrue(tileLayerVisible(1f, layerWidth = 960, frameWidth = 1080))
    }

    @Test fun mirrorsTheLeftCellOnlyWhenTheRowCanFitTwoCards() {
        assertEquals(561, mirroredTileLeft(1080, 60, 459))
        assertNull(mirroredTileLeft(1080, 561, 459))
        assertNull(mirroredTileLeft(1080, 60, 960))
        assertNull(mirroredTileLeft(1080, -2, 459))
        assertNull(mirroredTileLeft(1080, 60, 300))
    }
}
