package com.example.ui.theme

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
enum class AppThemePreset(
    val key: String,
    val arabicTitle: String,
    val subtitle: String,
    val previewBg: Color,
    val previewSurface: Color,
    val previewAccent: Color
) {
    LUXURY_DARK_GOLD(
        key = "luxury_dark_gold",
        arabicTitle = "داكن ذهبي فاخر",
        subtitle = "الأسود الفاخر مع لمسات الذهب الكلاسيكي للاستوديو",
        previewBg = Color(0xFF111113),
        previewSurface = Color(0xFF1A1A1E),
        previewAccent = Color(0xFFC9A45C)
    ),
    CLEAN_LIGHT(
        key = "clean_light",
        arabicTitle = "فاتح كلاسيكي",
        subtitle = "خلفية عاجية ناعمة وورق نقي لوضوح مثالي نهاراً",
        previewBg = Color(0xFFF6F5F1),
        previewSurface = Color(0xFFFFFFFF),
        previewAccent = Color(0xFF18181B)
    ),
    MIDNIGHT_NAVY(
        key = "midnight_navy",
        arabicTitle = "كحلي ملكي",
        subtitle = "أزرق ليلي عميق مع تفاصيل ذهبية دافئة وتباين مريح للعين",
        previewBg = Color(0xFF0B1221),
        previewSurface = Color(0xFF131E36),
        previewAccent = Color(0xFFE2BA68)
    ),
    WARM_EMERALD(
        key = "warm_emerald",
        arabicTitle = "زمردي هادئ",
        subtitle = "أبيض عاجي هادئ مع أخضر زمردي عميق ولمسة ذهبية راقية",
        previewBg = Color(0xFFF2F6F3),
        previewSurface = Color(0xFFFFFFFF),
        previewAccent = Color(0xFF145943)
    ),
    SYSTEM(
        key = "system",
        arabicTitle = "تلقائي حسب النظام",
        subtitle = "يتبدّل تلقائياً بين الفاتح والداكن حسب إعدادات الهاتف",
        previewBg = Color(0xFF27272A),
        previewSurface = Color(0xFFF6F5F1),
        previewAccent = Color(0xFFC9A45C)
    );

    companion object {
        fun fromKey(raw: String?): AppThemePreset =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: SYSTEM
    }
}

class ThemePreferenceStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _themePreset = MutableStateFlow(
        AppThemePreset.fromKey(prefs.getString(KEY_THEME_PRESET, AppThemePreset.SYSTEM.key))
    )
    val themePreset: StateFlow<AppThemePreset> = _themePreset.asStateFlow()

    fun setTheme(preset: AppThemePreset) {
        if (_themePreset.value == preset) return
        _themePreset.value = preset
        prefs.edit().putString(KEY_THEME_PRESET, preset.key).apply()
    }

    companion object {
        private const val PREFS_NAME = "farouk_studio_prefs"
        private const val KEY_THEME_PRESET = "app_theme_preset"
    }
}
