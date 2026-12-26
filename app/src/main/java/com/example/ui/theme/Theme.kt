package com.example.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization

enum class AppThemeStyle(
    val arabicName: String,
    val englishName: String,
    val subtitle: String,
    val englishSubtitle: String,
    val previewPrimary: Color,
    val previewBg: Color
) {
    OBSIDIAN_GOLD(
        arabicName = "الفخامة الذهبية",
        englishName = "Obsidian Gold",
        subtitle = "أوبسيديان وذهب كلاسيكي فاخر",
        englishSubtitle = "Classic luxury obsidian and gold",
        previewPrimary = StudioGold,
        previewBg = StudioDarkBackground
    ),
    ROYAL_SAPPHIRE(
        arabicName = "الياقوت الملكي",
        englishName = "Royal Sapphire",
        subtitle = "أزرق ملكي هادئ وعالي الوضوح",
        englishSubtitle = "Calm, crisp royal blue",
        previewPrimary = SapphireAccentDark,
        previewBg = SapphireDarkBg
    ),
    EMERALD_VELVET(
        arabicName = "المخمل الزمردي",
        englishName = "Emerald Velvet",
        subtitle = "أخضر زمردي أنيق ومريح للعين",
        englishSubtitle = "Refined, easy-on-the-eyes emerald",
        previewPrimary = VelvetAccentDark,
        previewBg = VelvetDarkBg
    ),
    ROSE_CHAMPAGNE(
        arabicName = "الورد الشامبانيا",
        englishName = "Rose Champagne",
        subtitle = "لمسة دافئة مثالية لحفلات الزفاف",
        englishSubtitle = "Warm editorial tone ideal for weddings",
        previewPrimary = RoseAccentDark,
        previewBg = RoseDarkBg
    ),
    AMETHYST_LUXE(
        arabicName = "الجمشت الفاخر",
        englishName = "Amethyst Luxe",
        subtitle = "بنفسجي عصري أنيق للتصوير الفني",
        englishSubtitle = "Modern purple for artistic photography",
        previewPrimary = AmethystAccentDark,
        previewBg = AmethystDarkBg
    );

    fun displayName(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishName else arabicName

    fun displaySubtitle(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishSubtitle else subtitle

    companion object {
        fun fromRaw(raw: String?): AppThemeStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OBSIDIAN_GOLD
    }
}

enum class AppThemeMode(val arabicLabel: String, val englishLabel: String) {
    SYSTEM("تلقائي", "System"),
    DARK("داكن", "Dark"),
    LIGHT("فاتح", "Light");

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel

    companion object {
        fun fromRaw(raw: String?): AppThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

@Immutable
data class StudioThemeExtras(
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val heroAccent: Color,
    val isDark: Boolean
) {
    /** The accent for words on a light card, darkened until small text can be read; on dark it is the accent itself. */
    val accentText: Color = if (isDark) accent else readableOnLight(accent)
}

/** WCAG AA for small text: at least 4.5 to 1 against the app's light grey background. */
internal fun readableOnLight(color: Color): Color {
    var dark = color
    repeat(20) {
        if ((0.90f + 0.05f) / (dark.luminance() + 0.05f) >= 4.5f) return dark
        dark = lerp(dark, Color.Black, 0.08f)
    }
    return dark
}

val LocalStudioTheme = staticCompositionLocalOf {
    StudioThemeExtras(
        accent = StudioGold,
        onAccent = StudioObsidian,
        accentContainer = StudioGoldContainer,
        onAccentContainer = StudioOnGoldContainer,
        heroStart = StudioObsidian,
        heroEnd = StudioCharcoal,
        heroAccent = StudioGold,
        isDark = false
    )
}

@Composable
fun studioAccentColor(): Color = LocalStudioTheme.current.accent

object StudioThemePrefs {
    private const val PREFS_NAME = "farouk_studio_theme_prefs"
    private const val KEY_STYLE = "theme_style"
    private const val KEY_MODE = "theme_mode"

    fun loadStyle(context: Context): AppThemeStyle {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, null)
        return AppThemeStyle.fromRaw(raw)
    }

    fun loadMode(context: Context): AppThemeMode {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MODE, null)
        return AppThemeMode.fromRaw(raw)
    }

    fun saveStyle(context: Context, style: AppThemeStyle) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STYLE, style.name)
            .apply()
    }

    fun saveMode(context: Context, mode: AppThemeMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.name)
            .apply()
    }
}

private fun buildLightScheme(
    primary: Color,
    onPrimary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    secondary: Color,
    background: Color,
    surfaceVariant: Color,
    outline: Color
): ColorScheme = lightColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = secondary,
    onSecondary = StudioPaperSurface,
    secondaryContainer = surfaceVariant,
    onSecondaryContainer = StudioObsidian,
    tertiary = StudioEmerald,
    onTertiary = StudioPaperSurface,
    tertiaryContainer = StudioEmeraldContainer,
    onTertiaryContainer = StudioEmerald,
    background = background,
    onBackground = StudioObsidian,
    surface = StudioPaperSurface,
    onSurface = StudioObsidian,
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = StudioSlateText,
    outline = outline,
    outlineVariant = surfaceVariant,
    surfaceTint = StudioPaperSurface,
    surfaceContainerLowest = StudioPaperSurface,
    surfaceContainerLow = StudioPaperSurface,
    surfaceContainer = StudioPaperSurface,
    surfaceContainerHigh = StudioPaperSurface,
    surfaceContainerHighest = surfaceVariant,
    error = StudioCrimson,
    onError = StudioPaperSurface,
    errorContainer = StudioCrimsonContainer,
    onErrorContainer = StudioCrimson
)

private fun buildDarkScheme(
    primary: Color,
    onPrimary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    background: Color,
    surface: Color,
    surfaceVariant: Color,
    outline: Color
): ColorScheme = darkColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = primary,
    onSecondary = onPrimary,
    secondaryContainer = surfaceVariant,
    onSecondaryContainer = StudioDarkOnSurface,
    tertiary = StudioDarkEmerald,
    onTertiary = StudioObsidian,
    tertiaryContainer = StudioDarkEmeraldContainer,
    onTertiaryContainer = StudioDarkEmerald,
    background = background,
    onBackground = StudioDarkOnSurface,
    surface = surface,
    onSurface = StudioDarkOnSurface,
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = StudioDarkMuted,
    outline = outline,
    outlineVariant = surfaceVariant,
    surfaceTint = surface,
    surfaceContainerLowest = background,
    surfaceContainerLow = surface,
    surfaceContainer = surface,
    surfaceContainerHigh = surface,
    surfaceContainerHighest = surfaceVariant,
    error = StudioDarkCrimson,
    onError = StudioObsidian,
    errorContainer = StudioDarkCrimsonContainer,
    onErrorContainer = StudioDarkCrimson
)

private fun resolvePalette(
    style: AppThemeStyle,
    isDark: Boolean
): Pair<ColorScheme, StudioThemeExtras> = when (style) {
    AppThemeStyle.OBSIDIAN_GOLD -> if (isDark) {
        buildDarkScheme(
            primary = StudioGold,
            onPrimary = StudioObsidian,
            primaryContainer = StudioDarkGoldContainer,
            onPrimaryContainer = StudioDarkOnGoldContainer,
            background = StudioDarkBackground,
            surface = StudioDarkSurface,
            surfaceVariant = StudioDarkSurfaceVariant,
            outline = StudioDarkBorder
        ) to StudioThemeExtras(
            accent = StudioGold,
            onAccent = StudioObsidian,
            accentContainer = StudioDarkGoldContainer,
            onAccentContainer = StudioDarkOnGoldContainer,
            heroStart = StudioObsidian,
            heroEnd = StudioCharcoal,
            heroAccent = StudioGold,
            isDark = true
        )
    } else {
        buildLightScheme(
            primary = StudioObsidian,
            onPrimary = StudioPaperSurface,
            primaryContainer = StudioGoldContainer,
            onPrimaryContainer = StudioOnGoldContainer,
            secondary = StudioGoldDark,
            background = StudioIvoryBackground,
            surfaceVariant = StudioWarmSurfaceVariant,
            outline = StudioHairlineBorder
        ) to StudioThemeExtras(
            accent = StudioGold,
            onAccent = StudioObsidian,
            accentContainer = StudioGoldContainer,
            onAccentContainer = StudioOnGoldContainer,
            heroStart = StudioObsidian,
            heroEnd = StudioCharcoal,
            heroAccent = StudioGold,
            isDark = false
        )
    }

    AppThemeStyle.ROYAL_SAPPHIRE -> if (isDark) {
        buildDarkScheme(
            primary = SapphireAccentDark,
            onPrimary = SapphireDarkBg,
            primaryContainer = SapphireAccentContainerDark,
            onPrimaryContainer = SapphireOnAccentContainerDark,
            background = SapphireDarkBg,
            surface = SapphireDarkSurface,
            surfaceVariant = SapphireDarkSurfaceVariant,
            outline = SapphireDarkBorder
        ) to StudioThemeExtras(
            accent = SapphireAccentDark,
            onAccent = SapphireDarkBg,
            accentContainer = SapphireAccentContainerDark,
            onAccentContainer = SapphireOnAccentContainerDark,
            heroStart = SapphireHeroStart,
            heroEnd = SapphireHeroEnd,
            heroAccent = SapphireAccentDark,
            isDark = true
        )
    } else {
        buildLightScheme(
            primary = SapphireAccentLight,
            onPrimary = StudioPaperSurface,
            primaryContainer = SapphireAccentContainerLight,
            onPrimaryContainer = SapphireOnAccentContainerLight,
            secondary = SapphireAccentLight,
            background = SapphireLightBg,
            surfaceVariant = SapphireLightSurfaceVariant,
            outline = SapphireLightBorder
        ) to StudioThemeExtras(
            accent = SapphireAccentLight,
            onAccent = StudioPaperSurface,
            accentContainer = SapphireAccentContainerLight,
            onAccentContainer = SapphireOnAccentContainerLight,
            heroStart = SapphireHeroStart,
            heroEnd = SapphireHeroEnd,
            heroAccent = SapphireAccentDark,
            isDark = false
        )
    }

    AppThemeStyle.EMERALD_VELVET -> if (isDark) {
        buildDarkScheme(
            primary = VelvetAccentDark,
            onPrimary = VelvetDarkBg,
            primaryContainer = VelvetAccentContainerDark,
            onPrimaryContainer = VelvetOnAccentContainerDark,
            background = VelvetDarkBg,
            surface = VelvetDarkSurface,
            surfaceVariant = VelvetDarkSurfaceVariant,
            outline = VelvetDarkBorder
        ) to StudioThemeExtras(
            accent = VelvetAccentDark,
            onAccent = VelvetDarkBg,
            accentContainer = VelvetAccentContainerDark,
            onAccentContainer = VelvetOnAccentContainerDark,
            heroStart = VelvetHeroStart,
            heroEnd = VelvetHeroEnd,
            heroAccent = VelvetAccentDark,
            isDark = true
        )
    } else {
        buildLightScheme(
            primary = VelvetAccentLight,
            onPrimary = StudioPaperSurface,
            primaryContainer = VelvetAccentContainerLight,
            onPrimaryContainer = VelvetOnAccentContainerLight,
            secondary = VelvetAccentLight,
            background = VelvetLightBg,
            surfaceVariant = VelvetLightSurfaceVariant,
            outline = VelvetLightBorder
        ) to StudioThemeExtras(
            accent = VelvetAccentLight,
            onAccent = StudioPaperSurface,
            accentContainer = VelvetAccentContainerLight,
            onAccentContainer = VelvetOnAccentContainerLight,
            heroStart = VelvetHeroStart,
            heroEnd = VelvetHeroEnd,
            heroAccent = VelvetAccentDark,
            isDark = false
        )
    }

    AppThemeStyle.ROSE_CHAMPAGNE -> if (isDark) {
        buildDarkScheme(
            primary = RoseAccentDark,
            onPrimary = RoseDarkBg,
            primaryContainer = RoseAccentContainerDark,
            onPrimaryContainer = RoseOnAccentContainerDark,
            background = RoseDarkBg,
            surface = RoseDarkSurface,
            surfaceVariant = RoseDarkSurfaceVariant,
            outline = RoseDarkBorder
        ) to StudioThemeExtras(
            accent = RoseAccentDark,
            onAccent = RoseDarkBg,
            accentContainer = RoseAccentContainerDark,
            onAccentContainer = RoseOnAccentContainerDark,
            heroStart = RoseHeroStart,
            heroEnd = RoseHeroEnd,
            heroAccent = RoseAccentDark,
            isDark = true
        )
    } else {
        buildLightScheme(
            primary = RoseAccentLight,
            onPrimary = StudioPaperSurface,
            primaryContainer = RoseAccentContainerLight,
            onPrimaryContainer = RoseOnAccentContainerLight,
            secondary = RoseAccentLight,
            background = RoseLightBg,
            surfaceVariant = RoseLightSurfaceVariant,
            outline = RoseLightBorder
        ) to StudioThemeExtras(
            accent = RoseAccentLight,
            onAccent = StudioPaperSurface,
            accentContainer = RoseAccentContainerLight,
            onAccentContainer = RoseOnAccentContainerLight,
            heroStart = RoseHeroStart,
            heroEnd = RoseHeroEnd,
            heroAccent = RoseAccentDark,
            isDark = false
        )
    }

    AppThemeStyle.AMETHYST_LUXE -> if (isDark) {
        buildDarkScheme(
            primary = AmethystAccentDark,
            onPrimary = AmethystDarkBg,
            primaryContainer = AmethystAccentContainerDark,
            onPrimaryContainer = AmethystOnAccentContainerDark,
            background = AmethystDarkBg,
            surface = AmethystDarkSurface,
            surfaceVariant = AmethystDarkSurfaceVariant,
            outline = AmethystDarkBorder
        ) to StudioThemeExtras(
            accent = AmethystAccentDark,
            onAccent = AmethystDarkBg,
            accentContainer = AmethystAccentContainerDark,
            onAccentContainer = AmethystOnAccentContainerDark,
            heroStart = AmethystHeroStart,
            heroEnd = AmethystHeroEnd,
            heroAccent = AmethystAccentDark,
            isDark = true
        )
    } else {
        buildLightScheme(
            primary = AmethystAccentLight,
            onPrimary = StudioPaperSurface,
            primaryContainer = AmethystAccentContainerLight,
            onPrimaryContainer = AmethystOnAccentContainerLight,
            secondary = AmethystAccentLight,
            background = AmethystLightBg,
            surfaceVariant = AmethystLightSurfaceVariant,
            outline = AmethystLightBorder
        ) to StudioThemeExtras(
            accent = AmethystAccentLight,
            onAccent = StudioPaperSurface,
            accentContainer = AmethystAccentContainerLight,
            onAccentContainer = AmethystOnAccentContainerLight,
            heroStart = AmethystHeroStart,
            heroEnd = AmethystHeroEnd,
            heroAccent = AmethystAccentDark,
            isDark = false
        )
    }
}

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun FaroukStudioTheme(
    themeStyle: AppThemeStyle = AppThemeStyle.OBSIDIAN_GOLD,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val effectiveDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> darkTheme
    }
    val (colorScheme, extras) = resolvePalette(themeStyle, effectiveDark)
    CompositionLocalProvider(LocalStudioTheme provides extras) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StudioTypography,
            shapes = StudioShapes,
            content = content
        )
    }
}
