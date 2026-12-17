package com.glasswidgets

import android.graphics.Path
import androidx.core.graphics.PathParser

/**
 * The tall lock screen digits. Every digit is a single stroked centre-line path drawn in a
 * 245 x 1000 cell (stroke 70, flat ends, rounded corners), so the clock stays razor sharp at any size
 * and costs nothing to draw. The shapes are our own geometry: straight sides closed by half-circles.
 */
object LockGlyphs {

    const val HEIGHT = 1000f
    const val CELL = 245f
    const val GAP = 50f
    const val COLON = 160f
    const val STROKE = 70f

    /** Colon dots: centre x inside the colon cell, centre y, radius. */
    const val DOT_X = 80f
    const val DOT_TOP_Y = 300f
    const val DOT_BOTTOM_Y = 740f
    const val DOT_R = 40f

    private val data: Map<Char, String> = mapOf(
        '0' to "M35 122.5A87.5 87.5 0 0 1 210 122.5V877.5A87.5 87.5 0 0 1 35 877.5Z",
        '1' to "M60 170L140 35V965",
        '2' to "M35 122.5A87.5 87.5 0 0 1 210 122.5C210 400 35 640 35 965H210",
        '3' to "M35 122.5A87.5 87.5 0 0 1 210 122.5V412.5A87.5 87.5 0 0 1 122.5 500" +
            "M85 500H122.5A87.5 87.5 0 0 1 210 587.5V877.5A87.5 87.5 0 0 1 35 877.5",
        '4' to "M35 35V640H210M165 35V965",
        '5' to "M210 35H50V440H122.5A87.5 87.5 0 0 1 210 527.5V877.5A87.5 87.5 0 0 1 35 877.5",
        '6' to "M210 122.5A87.5 87.5 0 0 0 35 122.5V522.5" +
            "M35 522.5A87.5 87.5 0 0 1 210 522.5V877.5A87.5 87.5 0 0 1 35 877.5Z",
        '7' to "M35 35H210C200 300 130 700 90 965",
        '8' to "M42.5 115A80 80 0 0 1 202.5 115V420A80 80 0 0 1 42.5 420Z" +
            "M35 587.5A87.5 87.5 0 0 1 210 587.5V877.5A87.5 87.5 0 0 1 35 877.5Z",
        '9' to "M35 877.5A87.5 87.5 0 0 0 210 877.5V477.5" +
            "M210 477.5A87.5 87.5 0 0 1 35 477.5V122.5A87.5 87.5 0 0 1 210 122.5V477.5Z"
    )

    private val cache = HashMap<Char, Path>()

    /** The path of one digit in cell units, or null for characters that have no digit. */
    fun path(ch: Char): Path? {
        cache[ch]?.let { return it }
        val text = data[ch] ?: return null
        val path = PathParser.createPathFromPathData(text) ?: return null
        cache[ch] = path
        return path
    }

    /** Total width of a time such as "9:38" in cell units (height is [HEIGHT]). */
    fun width(text: String): Float {
        var total = 0f
        var previousWasDigit = false
        for (ch in text) {
            if (ch == ':') {
                total += COLON
                previousWasDigit = false
            } else {
                if (previousWasDigit) total += GAP
                total += CELL
                previousWasDigit = true
            }
        }
        return total
    }
}
