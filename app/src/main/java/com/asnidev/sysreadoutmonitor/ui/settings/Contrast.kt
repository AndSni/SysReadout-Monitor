package com.asnidev.sysreadoutmonitor.ui.settings

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * WCAG 2.2 contrast of two colours (0xRRGGBB; an alpha byte is ignored). Pure, so the settings
 * colours and the widget colour choices can be checked in JVM tests and at run time.
 */
object Contrast {
    /** Text needs this much against its background (WCAG AA, normal text). */
    const val TEXT = 4.5

    /** Icons, borders, the slider track (WCAG AA, non-text). */
    const val NON_TEXT = 3.0

    /** Relative luminance, 0 (black) to 1 (white). */
    fun luminance(rgb: Int): Double {
        fun channel(shift: Int): Double {
            val c = ((rgb shr shift) and 0xFF) / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    /** The contrast ratio, 1 (same) to 21 (black on white). The order of [a] and [b] does not matter. */
    fun ratio(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }
}
