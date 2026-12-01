package com.asnidev.sysreadoutmonitor.ui.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Every colour role of the settings scheme, as 0xRRGGBB. Kept free of Compose so the contrast
 * tests can read it on the JVM. Roles not listed here are not used (M3 would fill them with its
 * purple baseline).
 */
data class SettingsPalette(
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val inversePrimary: Int,
    val secondary: Int,
    val onSecondary: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val tertiary: Int,
    val onTertiary: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val background: Int,
    val onBackground: Int,
    val surface: Int,
    val onSurface: Int,
    val surfaceVariant: Int,
    val onSurfaceVariant: Int,
    val inverseSurface: Int,
    val inverseOnSurface: Int,
    val error: Int,
    val onError: Int,
    val errorContainer: Int,
    val onErrorContainer: Int,
    val outline: Int,
    val outlineVariant: Int,
    val surfaceDim: Int,
    val surfaceBright: Int,
    val surfaceContainerLowest: Int,
    val surfaceContainerLow: Int,
    val surfaceContainer: Int,
    val surfaceContainerHigh: Int,
    val surfaceContainerHighest: Int,
) {
    /** Every surface that carries onSurface and onSurfaceVariant text (cards, sheets, dialogs, menus). */
    val surfaces: List<Int>
        get() = listOf(
            background, surface, surfaceVariant, surfaceDim, surfaceBright,
            surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest,
        )

    companion object {
        /** Spec 2.5, from the Breeze palette: the terminal pages' background and text. */
        val Dark = SettingsPalette(
            primary = 0x3DAEE9, onPrimary = 0x00263A,
            primaryContainer = 0x1B668F, onPrimaryContainer = 0xFCFCFC,
            inversePrimary = 0x0B63A8,
            secondary = 0xBDC3C7, onSecondary = 0x232627,
            secondaryContainer = 0x1B668F, onSecondaryContainer = 0xFCFCFC,
            tertiary = 0x1ABC9C, onTertiary = 0x00261F,
            tertiaryContainer = 0x186C60, onTertiaryContainer = 0xFCFCFC,
            background = 0x232627, onBackground = 0xFCFCFC,
            surface = 0x232627, onSurface = 0xFCFCFC,
            surfaceVariant = 0x31363B, onSurfaceVariant = 0xBDC3C7,
            inverseSurface = 0xFCFCFC, inverseOnSurface = 0x232627,
            error = 0xFF8A80, onError = 0x3B0905,
            errorContainer = 0x783228, onErrorContainer = 0xFFDAD6,
            // Breeze's intense black (#7F8C8D) is just under 4.5:1 here; a little lighter for borders and the slider track.
            outline = 0x8A9799, outlineVariant = 0x4D5357,
            // No surface lighter than #363B40: the primary blue must stay at 4.5:1 for text on all of them.
            surfaceDim = 0x1B1E20, surfaceBright = 0x363B40,
            surfaceContainerLowest = 0x1B1E20, surfaceContainerLow = 0x2A2E32,
            surfaceContainer = 0x31363B, surfaceContainerHigh = 0x33383D, surfaceContainerHighest = 0x363B40,
        )

        /** Spec 2.5: Breeze's light colours. The Breeze blue is too light for text here, so primary is darker. */
        val Light = SettingsPalette(
            primary = 0x0B63A8, onPrimary = 0xFFFFFF,
            primaryContainer = 0xD3EBFA, onPrimaryContainer = 0x00263A,
            inversePrimary = 0x3DAEE9,
            secondary = 0x4D5357, onSecondary = 0xFFFFFF,
            secondaryContainer = 0xD3EBFA, onSecondaryContainer = 0x232627,
            tertiary = 0x0E7C66, onTertiary = 0xFFFFFF,
            tertiaryContainer = 0xC8F0E6, onTertiaryContainer = 0x00261F,
            background = 0xFCFCFC, onBackground = 0x232627,
            surface = 0xFCFCFC, onSurface = 0x232627,
            surfaceVariant = 0xEFF0F1, onSurfaceVariant = 0x4D5357,
            inverseSurface = 0x31363B, inverseOnSurface = 0xEFF0F1,
            error = 0xB3261E, onError = 0xFFFFFF,
            errorContainer = 0xF9DEDC, onErrorContainer = 0x410E0B,
            // 3:1 also on the darkest light surface (#DEE0E2).
            outline = 0x72787B, outlineVariant = 0xC8CCCF,
            surfaceDim = 0xDEE0E2, surfaceBright = 0xFCFCFC,
            surfaceContainerLowest = 0xFFFFFF, surfaceContainerLow = 0xF7F8F8,
            surfaceContainer = 0xEFF0F1, surfaceContainerHigh = 0xE8E9EA, surfaceContainerHighest = 0xDEE0E2,
        )
    }
}

private fun c(rgb: Int) = Color(0xFF000000.toInt() or rgb)

/** Every role is given, so the light and dark builders give the same result; light is used for both. */
private fun SettingsPalette.scheme(): ColorScheme = lightColorScheme(
    primary = c(primary), onPrimary = c(onPrimary),
    primaryContainer = c(primaryContainer), onPrimaryContainer = c(onPrimaryContainer),
    inversePrimary = c(inversePrimary),
    secondary = c(secondary), onSecondary = c(onSecondary),
    secondaryContainer = c(secondaryContainer), onSecondaryContainer = c(onSecondaryContainer),
    tertiary = c(tertiary), onTertiary = c(onTertiary),
    tertiaryContainer = c(tertiaryContainer), onTertiaryContainer = c(onTertiaryContainer),
    background = c(background), onBackground = c(onBackground),
    surface = c(surface), onSurface = c(onSurface),
    surfaceVariant = c(surfaceVariant), onSurfaceVariant = c(onSurfaceVariant),
    surfaceTint = c(primary),
    inverseSurface = c(inverseSurface), inverseOnSurface = c(inverseOnSurface),
    error = c(error), onError = c(onError),
    errorContainer = c(errorContainer), onErrorContainer = c(onErrorContainer),
    outline = c(outline), outlineVariant = c(outlineVariant),
    scrim = Color.Black,
    surfaceBright = c(surfaceBright), surfaceDim = c(surfaceDim),
    surfaceContainerLowest = c(surfaceContainerLowest), surfaceContainerLow = c(surfaceContainerLow),
    surfaceContainer = c(surfaceContainer), surfaceContainerHigh = c(surfaceContainerHigh),
    surfaceContainerHighest = c(surfaceContainerHighest),
)

private val darkScheme = SettingsPalette.Dark.scheme()
private val lightScheme = SettingsPalette.Light.scheme()

/**
 * The settings screens' theme: a fixed Material 3 scheme from the Breeze palette, light or dark
 * as the system is. No dynamic colour (owner decision 2). System font and the M3 type scale.
 */
@Composable
fun SettingsTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) darkScheme else lightScheme, content = content)
}
