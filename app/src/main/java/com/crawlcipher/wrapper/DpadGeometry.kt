package com.crawlcipher.wrapper

import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.round

object DpadGeometry {
    const val VIEWPORT = 270f
    const val CENTER_RADIUS = 53f

    val DIRECTIONS = arrayOf(
        "\u001B[A", "\u001B[A\u001B[C", "\u001B[C", "\u001B[B\u001B[C",
        "\u001B[B", "\u001B[B\u001B[D", "\u001B[D", "\u001B[A\u001B[D"
    )

    // Returns 0..7 clockwise from north (matching Direction enum), or -1 for the center P button.
    fun directionAt(width: Float, height: Float, x: Float, y: Float): Int {
        val scale = width / VIEWPORT
        val dx = x - width / 2f
        val dy = y - height / 2f
        if (hypot(dx, dy) < CENTER_RADIUS * scale) return -1
        val angle = (Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 450.0) % 360.0
        return round(angle / 45.0).toInt() % 8
    }

    fun directionAllowed(mask: Int, dir: Int): Boolean = ((mask shr dir) and 1) != 0

    // Returns (leftMarginDp, placeAbovePad) so the focus strip never overlaps the pad's horizontal span.
    fun focusStripPlacement(
        screenWidthDp: Float, xDp: Int, sizeDp: Int, panelWidthDp: Int
    ): Pair<Int, Boolean> {
        val gap = 8
        val sideRoom = screenWidthDp - (xDp + sizeDp + gap) - panelWidthDp - gap
        return if (sideRoom >= 64) (xDp + sizeDp + gap) to false else 16 to true
    }
}
