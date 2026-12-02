package com.asnidev.sysreadoutmonitor.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {

    @Test
    fun knownPairs() {
        assertEquals(21.0, Contrast.ratio(0xFFFFFF, 0x000000), 1e-9)
        assertEquals(21.0, Contrast.ratio(0x000000, 0xFFFFFF), 1e-9)
        assertEquals(1.0, Contrast.ratio(0x3DAEE9, 0x3DAEE9), 1e-9)
        assertEquals(0.0, Contrast.luminance(0x000000), 1e-9)
        assertEquals(1.0, Contrast.luminance(0xFFFFFF), 1e-9)
        // The alpha byte is ignored.
        assertEquals(21.0, Contrast.ratio(0xFF000000.toInt(), 0x80FFFFFF.toInt()), 1e-9)
        // Spec 2.5's notes: Breeze red is too dark for text on the Breeze background, the Breeze blue too light on white.
        assertTrue(Contrast.ratio(0xED1515, 0x232627) < Contrast.TEXT)
        assertTrue(Contrast.ratio(0x1D99F3, 0xFCFCFC) < Contrast.TEXT)
        // #767676 on white is the usual 4.5:1 limit.
        assertEquals(4.54, Contrast.ratio(0x767676, 0xFFFFFF), 0.01)
    }

    @Test
    fun everyTextPairReadsInBothSchemes() {
        for ((name, p) in schemes) {
            val pairs = listOf(
                "onPrimary/primary" to (p.onPrimary to p.primary),
                "onPrimaryContainer/primaryContainer" to (p.onPrimaryContainer to p.primaryContainer),
                "onSecondary/secondary" to (p.onSecondary to p.secondary),
                "onSecondaryContainer/secondaryContainer" to (p.onSecondaryContainer to p.secondaryContainer),
                "onTertiary/tertiary" to (p.onTertiary to p.tertiary),
                "onTertiaryContainer/tertiaryContainer" to (p.onTertiaryContainer to p.tertiaryContainer),
                "onBackground/background" to (p.onBackground to p.background),
                "onError/error" to (p.onError to p.error),
                "onErrorContainer/errorContainer" to (p.onErrorContainer to p.errorContainer),
                "inverseOnSurface/inverseSurface" to (p.inverseOnSurface to p.inverseSurface),
                "inversePrimary/inverseSurface" to (p.inversePrimary to p.inverseSurface),
            ) + p.surfaces.flatMap { s ->
                // Text on every surface: body, supporting text, text buttons and links, error text.
                listOf(
                    "onSurface/${hex(s)}" to (p.onSurface to s),
                    "onSurfaceVariant/${hex(s)}" to (p.onSurfaceVariant to s),
                    "primary/${hex(s)}" to (p.primary to s),
                    "error/${hex(s)}" to (p.error to s),
                )
            }
            pairs.forEach { (pair, colours) ->
                val r = Contrast.ratio(colours.first, colours.second)
                assertTrue("$name $pair is $r", r >= Contrast.TEXT)
            }
        }
    }

    @Test
    fun iconsAndBordersStandOut() {
        for ((name, p) in schemes) {
            p.surfaces.forEach { s ->
                assertTrue("$name primary on ${hex(s)}", Contrast.ratio(p.primary, s) >= Contrast.NON_TEXT)
                assertTrue("$name outline on ${hex(s)}", Contrast.ratio(p.outline, s) >= Contrast.NON_TEXT)
            }
            // A switch's selected track (primary) against the screen, and its thumb (onPrimary) on it.
            assertTrue("$name primary on surface", Contrast.ratio(p.primary, p.surface) >= Contrast.NON_TEXT)
        }
    }

    @Test
    fun specValues() {
        val dark = SettingsPalette.Dark
        assertEquals(0x232627, dark.surface)
        assertEquals(0x31363B, dark.surfaceContainer)
        assertEquals(0xFCFCFC, dark.onSurface)
        assertEquals(0xBDC3C7, dark.onSurfaceVariant)
        assertEquals(0x3DAEE9, dark.primary)
        assertEquals(0x00263A, dark.onPrimary)
        assertEquals(0xFF8A80, dark.error)
        val light = SettingsPalette.Light
        assertEquals(0xFCFCFC, light.surface)
        assertEquals(0x232627, light.onSurface)
        assertEquals(0x0B63A8, light.primary)
        assertEquals(0xB3261E, light.error)
    }

    private val schemes = listOf("dark" to SettingsPalette.Dark, "light" to SettingsPalette.Light)

    private fun hex(rgb: Int) = String.format("#%06X", rgb)
}
