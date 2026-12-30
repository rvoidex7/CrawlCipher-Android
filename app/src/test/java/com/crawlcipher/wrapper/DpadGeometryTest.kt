package com.crawlcipher.wrapper

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class DpadGeometryTest {
    private val expectedKeys = arrayOf(
        "\u001B[A", "\u001B[A\u001B[C", "\u001B[C", "\u001B[B\u001B[C",
        "\u001B[B", "\u001B[B\u001B[D", "\u001B[D", "\u001B[A\u001B[D"
    )

    @Test
    fun mapsAllEightWedgesClockwiseFromNorthAtEverySliderSize() {
        for (size in listOf(180f, 280f, 380f)) {
            for (dir in 0..7) {
                val radians = Math.toRadians(dir * 45.0)
                val radius = size * 0.35f
                val x = size / 2f + sin(radians).toFloat() * radius
                val y = size / 2f - cos(radians).toFloat() * radius
                assertEquals("dir $dir at size $size", dir, DpadGeometry.directionAt(size, size, x, y))
                assertEquals(expectedKeys[dir], DpadGeometry.DIRECTIONS[dir])
            }
        }
    }

    @Test
    fun centerRegionReturnsMinusOneAndScalesWithPadSize() {
        for (size in listOf(180f, 280f, 380f)) {
            val centerRadius = DpadGeometry.CENTER_RADIUS * size / DpadGeometry.VIEWPORT
            assertEquals(-1, DpadGeometry.directionAt(size, size, size / 2f, size / 2f))
            assertEquals(-1, DpadGeometry.directionAt(size, size, size / 2f, size / 2f - centerRadius * 0.9f))
            assertEquals(0, DpadGeometry.directionAt(size, size, size / 2f, size / 2f - centerRadius * 1.1f))
        }
    }

    @Test
    fun availabilityMaskMatchesWedgeBits() {
        val mask = (1 shl 0) or (1 shl 2) or (1 shl 5)
        for (dir in 0..7) {
            assertEquals(dir in listOf(0, 2, 5), DpadGeometry.directionAllowed(mask, dir))
        }
        for (dir in 0..7) {
            assertEquals(false, DpadGeometry.directionAllowed(0, dir))
        }
    }

    @Test
    fun focusStripAvoidsPadHorizontalSpan() {
        val (wideLeft, wideAbove) = DpadGeometry.focusStripPlacement(800f, 100, 280, 208)
        assertEquals(388, wideLeft)
        assertEquals(false, wideAbove)

        val (narrowLeft, narrowAbove) = DpadGeometry.focusStripPlacement(360f, 0, 280, 208)
        assertEquals(16, narrowLeft)
        assertEquals(true, narrowAbove)
    }
}
