package com.example.keepnotes.utils

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

object LocaleManager {
    private const val PREF = "keepnotes_prefs"
    private const val KEY_LANGUAGE = "app_language"
    const val LANG_TR = "tr"
    const val LANG_EN = "en"

    fun getLanguage(context: Context): String {
        val saved = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, LANG_TR)
        return if (saved == LANG_EN) LANG_EN else LANG_TR
    }

    fun setLanguage(context: Context, lang: String) {
        val normalized = if (lang == LANG_EN) LANG_EN else LANG_TR
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, normalized)
            .apply()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(normalized))
    }

    fun applySavedLocale(context: Context) {
        val lang = getLanguage(context)
        val current = AppCompatDelegate.getApplicationLocales()
        if (current.isEmpty || current.get(0)?.language != lang) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang))
        }
    }
}
