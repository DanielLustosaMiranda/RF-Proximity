package com.rfproximity.wifianalyzer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SignalStrong = Color(0xFF00E676)
val SignalGood = Color(0xFF00E5FF)
val SignalMedium = Color(0xFFFFCA28)
val SignalWeak = Color(0xFFFF7043)
val SignalCritical = Color(0xFFEF5350)

private val DarkPalette = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF002B40),
    primaryContainer = Color(0xFF0B3B54),
    onPrimaryContainer = Color(0xFFC8ECFF),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF0D4C45),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = Color(0xFFFBBF24),
    background = Color(0xFF090F17),
    onBackground = Color(0xFFE6EDF6),
    surface = Color(0xFF101826),
    onSurface = Color(0xFFE6EDF6),
    surfaceVariant = Color(0xFF1A2436),
    onSurfaceVariant = Color(0xFF9FB0C7),
    outline = Color(0xFF314159),
    error = Color(0xFFF87171),
    errorContainer = Color(0xFF4C1D24),
    onErrorContainer = Color(0xFFFECACA)
)

private val LightPalette = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF082F49),
    secondary = Color(0xFF0D9488),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF042F2E),
    tertiary = Color(0xFFD97706),
    background = Color(0xFFF3F6FA),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE5ECF5),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

@Composable
fun RfProximityTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkPalette else LightPalette,
        content = content
    )
}
