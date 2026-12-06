package com.pixelassembly.clarity.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ClarityDarkColorScheme = darkColorScheme(
    primary = CalmTeal,
    onPrimary = Color(0xFF042F2E),
    primaryContainer = CalmTealContainer,
    onPrimaryContainer = CalmTeal,
    secondary = SoftIndigo,
    onSecondary = Color(0xFF0A1E36),
    secondaryContainer = SoftIndigoContainer,
    onSecondaryContainer = SoftIndigo,
    tertiary = WarmAmber,
    onTertiary = Color(0xFF2C1D04),
    tertiaryContainer = WarmAmberContainer,
    onTertiaryContainer = WarmAmber,
    error = SoftRose,
    onError = Color(0xFF330D17),
    errorContainer = SoftRoseContainer,
    onErrorContainer = SoftRose,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = TextSecondary,
    outline = SlateBorder
)

private val ClarityLightColorScheme = lightColorScheme(
    primary = DeepTeal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF134E4A),
    secondary = Color(0xFF1D4ED8),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDBEAFE),
    onSecondaryContainer = Color(0xFF1E3A8A),
    tertiary = Color(0xFFB45309),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    error = Color(0xFFBE123C),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF881337),
    background = MistBg,
    onBackground = InkPrimary,
    surface = MistSurface,
    onSurface = InkPrimary,
    surfaceVariant = MistSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    outline = Color(0xFFCBD5E1)
)

@Composable
fun ClarityTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ClarityDarkColorScheme else ClarityLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
