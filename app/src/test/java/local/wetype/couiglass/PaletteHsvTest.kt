package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteHsvTest {
    @Test fun thumbCentersMatchTheSpectrumInBothDirections() {
        val forward = HueTrack(888f, 3f, rtl = false, padding = 48f)
        val reverse = HueTrack(888f, 3f, rtl = true, padding = 48f)
        assertEquals(804f, forward.span, 0f)
        for (i in 0..6) {
            val x = 42f + 134f * i
            assertEquals(x, forward.thumb(i * 60f), .001f)
            assertEquals(888f - x, reverse.thumb(i * 60f), .001f)
        }
        assertEquals(forward.start, forward.thumb(-1f), 0f)
        assertEquals(forward.end, forward.thumb(361f), 0f)
    }

    @Test fun aFullPressKeepsBothCapsAndTheThumbInsideTheCardDuringOverscroll() {
        for (density in listOf(1f, 2.625f, 3f, 4f)) {
            val width = 296f * density
            val padding = 16f * density
            val track = HueTrack(width, density, false, padding)
            for (drag in listOf(-999f, -16f, 0f, 9f, 999f)) {
                val shift = track.travel(drag)
                val left = padding + shift + track.start - 14f * density
                val right = padding + shift + track.end + 14f * density
                assertTrue(left > 0f && right < width + 2f * padding)
                assertEquals(width, right - left, .001f)
                assertEquals((left + right) / 2, padding + shift + track.thumb(180f), .001f)
                assertTrue(padding + shift + track.thumb(0f) - 11f * density > left)
                assertTrue(padding + shift + track.thumb(360f) + 11f * density < right)
            }
        }
    }

    @Test fun narrowRailHasNoReversedSpanOrOverscroll() {
        val track = HueTrack(30f, 3f, true, 0f)
        assertEquals(0f, track.span, 0f)
        assertEquals(15f, track.thumb(240f), 0f)
        assertEquals(0f, track.travel(20f), 0f)
    }

    @Test fun bothRedEndpointsAndEverySpectrumStopProduceTheExpectedRgb() {
        val stops = intArrayOf(0xff0000, 0xffff00, 0x00ff00, 0x00ffff, 0x0000ff, 0xff00ff, 0xff0000)
        for ((index, rgb) in stops.withIndex()) {
            val cursor = PaletteHsv(index * 60f, 1f, 1f)
            assertEquals(rgb or 0xff000000.toInt(), cursor.rgb)
            assertSame(cursor, paletteCursor(cursor.rgb, cursor))
        }
    }

    @Test fun quantizedRgbEchoKeepsTheExactFloatDuringDrag() {
        for (hue in listOf(.001f, 101.23f, 239.415f, 359.999f, 360f)) {
            val cursor = PaletteHsv(hue, .012f, .081f)
            assertSame(cursor, paletteCursor(cursor.rgb, cursor))
        }
    }

    @Test fun editingRedBrightnessKeepsTheNearbyEndpoint() {
        val right = PaletteHsv(355f, 1f, 1f).withChannels(0f, 1f, .8f)
        val left = PaletteHsv(5f, 1f, 1f).withChannels(0f, 1f, .8f)
        assertEquals(360f, right.hue, 0f)
        assertEquals(0f, left.hue, 0f)
        assertEquals(left.rgb, right.rgb)
    }

    @Test fun grayWhiteAndBlackRememberTheSelectedHueUntilColorReturns() {
        val blue = PaletteHsv(240f, .75f, .85f)
        val black = blue.withChannels(0f, 0f, 0f)
        assertEquals(blue.copy(brightness = 0f), black)
        assertEquals(0xff000000.toInt(), black.rgb)
        val white = black.withChannels(0f, 0f, 1f)
        assertEquals(0xffffffff.toInt(), white.rgb)
        val gray = white.withChannels(0f, 0f, .4f)
        assertEquals(PaletteHsv(240f, 0f, .4f), gray)
        assertEquals(0xff666666.toInt(), gray.rgb)
        val green = gray.copy(hue = 120f)
        assertSame(green, paletteCursor(gray.rgb, green))
        assertEquals(0xff006600.toInt(), green.copy(saturation = 1f).rgb)
    }
}
