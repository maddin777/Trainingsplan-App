package de.martin.trainingsplan.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.settings.DayColorPalette
import de.martin.trainingsplan.domain.settings.ThemeMode

/** Tagestypfarben im aktuellen Schema (/PF6020/). */
@Immutable
data class DayTypeColors(private val palette: DayColors.Palette) {
    fun container(type: DayType): Color = Color(palette.of(type))
    fun content(type: DayType): Color = Color(DayColors.onColor(palette.of(type)))
}

val LocalDayTypeColors = staticCompositionLocalOf { DayTypeColors(DayColors.palette(DayColorPalette.STANDARD, false)) }

/** Große Tasten-Modus /LE890/ (96 dp bzw. 64 dp, /PF6030/). */
val LocalLargeButtons = staticCompositionLocalOf { true }

private val LightColors = lightColorScheme(
    primary = Color(0xFF8E2A2A),
    onPrimary = Color.White,
    secondary = Color(0xFF455A64),
    onSecondary = Color.White,
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB4A9),
    onPrimary = Color(0xFF561E19),
    secondary = Color(0xFFB0BEC5),
    onSecondary = Color(0xFF1C313A),
)

/**
 * /PF6010/ Material 3, helles/dunkles Schema nach /LE885/; feste Semantikfarben für Tagestypen (kein Dynamic Color).
 */
@Composable
fun TrainingsplanTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    palette: DayColorPalette = DayColorPalette.STANDARD,
    largeButtons: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    CompositionLocalProvider(
        LocalDayTypeColors provides DayTypeColors(DayColors.palette(palette, dark)),
        LocalLargeButtons provides largeButtons,
    ) {
        MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
    }
}
