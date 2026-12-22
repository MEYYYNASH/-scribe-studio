package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val ScribeDarkColorScheme = darkColorScheme(
    primary = StudioViolet,
    onPrimary = Color.White,
    primaryContainer = StudioDeepViolet,
    onPrimaryContainer = StudioLavender,
    secondary = AcousticCyan,
    onSecondary = ObsidianBlack,
    secondaryContainer = Color(0xFF12323E),
    onSecondaryContainer = AcousticCyan,
    tertiary = StudioLavender,
    background = ObsidianBlack,
    onBackground = TextPrimaryDark,
    surface = CharcoalSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = CharcoalElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianBlack,
    surfaceContainerLow = CharcoalSurface,
    surfaceContainer = CharcoalElevated,
    surfaceContainerHigh = CharcoalHighlight,
    outline = GlassBorderDark,
    outlineVariant = GlassBorderDark.copy(alpha = 0.55f),
    error = RoseError,
    onError = Color.White
)

private val ScribeLightColorScheme = lightColorScheme(
    primary = LightPrimaryViolet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF3B0764),
    secondary = Color(0xFF0891B2),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF083344),
    tertiary = StudioViolet,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceElevated,
    surfaceContainerHigh = Color(0xFFE4E2F2),
    outline = LightBorder,
    outlineVariant = LightBorder.copy(alpha = 0.7f),
    error = RoseError,
    onError = Color.White
)

val ScribeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ScribeStudioTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ScribeDarkColorScheme else ScribeLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ScribeTypography,
        shapes = ScribeShapes,
        content = content
    )
}
