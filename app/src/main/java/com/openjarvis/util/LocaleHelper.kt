package com.openjarvis.util

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Runtime locale & RTL helper compatible with Android 8.1 (API 26/27) and newer.
 * Defaults to Egyptian Arabic ("ar") unless the user switches to English ("en").
 */
object LocaleHelper {
    private const val PREFS_LOCALE = "jarvis_locale_prefs"
    private const val KEY_LANG = "ui_language"
    const val LANG_ARABIC = "ar"
    const val LANG_ENGLISH = "en"

    fun getLanguage(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_LOCALE, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LANG, LANG_ARABIC) ?: LANG_ARABIC
    }

    fun setLanguage(context: Context, languageCode: String) {
        val normalized = if (languageCode.startsWith("en", ignoreCase = true)) LANG_ENGLISH else LANG_ARABIC
        context.getSharedPreferences(PREFS_LOCALE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANG, normalized)
            .apply()
    }

    fun isRtl(context: Context): Boolean = getLanguage(context) == LANG_ARABIC

    fun wrapContext(base: Context): Context {
        val lang = getLanguage(base)
        val locale = if (lang == LANG_ARABIC) Locale("ar", "EG") else Locale("en", "US")
        Locale.setDefault(locale)

        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
