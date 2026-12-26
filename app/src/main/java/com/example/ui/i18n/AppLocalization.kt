package com.example.ui.i18n

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

enum class AppLanguage(
    val code: String,
    val nativeLabel: String,
    val subtitleAr: String,
    val subtitleEn: String
) {
    ARABIC(
        code = "ar",
        nativeLabel = "العربية",
        subtitleAr = "الواجهة العربية (من اليمين لليسار)",
        subtitleEn = "Arabic interface (RTL)"
    ),
    ENGLISH(
        code = "en",
        nativeLabel = "English",
        subtitleAr = "واجهة إنجليزية صحيحة (من اليسار لليمين)",
        subtitleEn = "English interface (LTR)"
    );

    val isEnglish: Boolean get() = this == ENGLISH
    val isArabic: Boolean get() = this == ARABIC

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: ARABIC
    }
}

object AppLocalization {
    private const val PREFS_NAME = "farouk_studio_theme_prefs"
    private const val KEY_LANGUAGE = "app_language"

    @Volatile
    var currentLanguage: AppLanguage = AppLanguage.ARABIC
        private set

    fun isEnglish(): Boolean = currentLanguage == AppLanguage.ENGLISH

    fun locale(language: AppLanguage = currentLanguage): Locale =
        if (language == AppLanguage.ENGLISH) Locale.US else Locale.forLanguageTag("ar-EG")

    fun setLanguage(language: AppLanguage) {
        currentLanguage = language
    }

    fun load(context: Context): AppLanguage {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, null)
        val loaded = AppLanguage.fromCode(raw)
        currentLanguage = loaded
        return loaded
    }

    fun save(context: Context, language: AppLanguage) {
        currentLanguage = language
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, language.code)
            .apply()
    }

    fun tr(ar: String, en: String): String = if (isEnglish()) en else ar

    fun formatCurrencyLabel(rawCurrency: String, language: AppLanguage = currentLanguage): String {
        val trimmed = rawCurrency.trim().ifBlank { "ج.م" }
        if (language == AppLanguage.ENGLISH) {
            return when (trimmed) {
                "ج.م", "ج.م.", "جنيه", "جنيه مصري", "جم" -> "EGP"
                "ر.س", "ريال", "ريال سعودي" -> "SAR"
                "د.إ", "درهم", "درهم إماراتي" -> "AED"
                "د.ك", "دينار", "دينار كويتي" -> "KWD"
                "ر.ق", "ريال قطري" -> "QAR"
                "د.أ", "دينار أردني" -> "JOD"
                else -> trimmed
            }
        }
        return trimmed
    }
}

/** Keeps a typed name or number in its own direction, so an Arabic name inside an English line doesn't pull the date apart. */
fun ownDirection(text: String): String = if (text.isBlank()) text else "\u2068$text\u2069"

/** A receipt number always reads "#FS-260001", also inside an Arabic line. */
fun receiptLabel(number: String): String = "\u2066#$number\u2069"

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ARABIC }

@Composable
fun tr(ar: String, en: String): String =
    if (LocalAppLanguage.current == AppLanguage.ENGLISH) en else ar

@Composable
fun localizedCurrency(rawCurrency: String): String =
    AppLocalization.formatCurrencyLabel(rawCurrency, LocalAppLanguage.current)
