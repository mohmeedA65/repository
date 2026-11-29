package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudioLightColorScheme = lightColorScheme(
    primary = StudioObsidian,
    onPrimary = StudioPaperSurface,
    primaryContainer = StudioGoldContainer,
    onPrimaryContainer = StudioOnGoldContainer,
    secondary = StudioGoldDark,
    onSecondary = StudioPaperSurface,
    secondaryContainer = StudioWarmSurfaceVariant,
    onSecondaryContainer = StudioObsidian,
    tertiary = StudioEmerald,
    onTertiary = StudioPaperSurface,
    tertiaryContainer = StudioEmeraldContainer,
    onTertiaryContainer = StudioEmerald,
    background = StudioIvoryBackground,
    onBackground = StudioObsidian,
    surface = StudioPaperSurface,
    onSurface = StudioObsidian,
    surfaceVariant = StudioWarmSurfaceVariant,
    onSurfaceVariant = StudioSlateText,
    outline = StudioHairlineBorder,
    outlineVariant = StudioWarmSurfaceVariant,
    error = StudioCrimson,
    onError = StudioPaperSurface,
    errorContainer = StudioCrimsonContainer,
    onErrorContainer = StudioCrimson,
)

private val StudioDarkColorScheme = darkColorScheme(
    primary = StudioGold,
    onPrimary = StudioObsidian,
    primaryContainer = StudioDarkGoldContainer,
    onPrimaryContainer = StudioDarkOnGoldContainer,
    secondary = StudioGold,
    onSecondary = StudioObsidian,
    secondaryContainer = StudioDarkSurfaceVariant,
    onSecondaryContainer = StudioDarkOnSurface,
    tertiary = StudioEmeraldContainer,
    onTertiary = StudioObsidian,
    tertiaryContainer = StudioEmerald,
    onTertiaryContainer = StudioEmeraldContainer,
    background = StudioDarkBackground,
    onBackground = StudioDarkOnSurface,
    surface = StudioDarkSurface,
    onSurface = StudioDarkOnSurface,
    surfaceVariant = StudioDarkSurfaceVariant,
    onSurfaceVariant = StudioDarkMuted,
    outline = StudioDarkBorder,
    outlineVariant = StudioDarkSurfaceVariant,
    error = StudioCrimsonContainer,
    onError = StudioCrimson,
    errorContainer = StudioCrimson,
    onErrorContainer = StudioCrimsonContainer,
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun FaroukStudioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content
    )
}
