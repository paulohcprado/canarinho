package org.canarinho.voice.util

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import org.canarinho.voice.ai.CanarinhoEngineManager
import java.util.Locale

object AppLocaleManager {
    const val LANG_PT = "pt"
    const val LANG_EN = "en"
    const val LANG_ES = "es"

    private const val KEY_APP_LOCALE = "app_locale_tag"
    private const val KEY_APP_LOCALE_CHOSEN = "app_locale_chosen"

    val supportedTags = listOf(LANG_PT, LANG_EN, LANG_ES)

    fun hasUserChosenLocale(context: Context): Boolean {
        val prefs = context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_APP_LOCALE_CHOSEN, false)
    }

    fun getCurrentLocaleTag(context: Context): String {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        if (!appLocales.isEmpty) {
            val lang = appLocales[0]?.language?.lowercase(Locale.ROOT)
            if (lang in supportedTags) return lang!!
        }
        val prefs = context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_APP_LOCALE, null)
        if (saved in supportedTags) return saved!!
        val sysLang = Locale.getDefault().language.lowercase(Locale.ROOT)
        return when (sysLang) {
            LANG_EN -> LANG_EN
            LANG_ES -> LANG_ES
            else -> LANG_PT
        }
    }

    fun getShortBadge(tag: String): String {
        return when (tag) {
            LANG_EN -> "EN"
            LANG_ES -> "ES"
            else -> "PT"
        }
    }

    fun applySavedLocale(context: Context) {
        if (!hasUserChosenLocale(context)) return
        val tag = getCurrentLocaleTag(context)
        val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (!current.startsWith(tag)) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
        }
    }

    fun selectLanguage(
        context: Context,
        tag: String,
        syncDictationLanguage: Boolean = false
    ) {
        val normalized = if (tag in supportedTags) tag else LANG_PT
        val prefs = context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_APP_LOCALE, normalized)
            .putBoolean(KEY_APP_LOCALE_CHOSEN, true)
        if (syncDictationLanguage) {
            editor.putString("language_code", normalized)
        }
        editor.apply()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(normalized))
    }

    /**
     * Ensures Services (FloatingPillService, IME, Quick Settings Tile) resolve localized strings
     * consistently across Android 8-12 (where Services do not extend AppCompatActivity) and Android 13+.
     */
    fun localizedContext(base: Context): Context {
        if (!hasUserChosenLocale(base)) return base
        val tag = getCurrentLocaleTag(base)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return base
        }
        val locale = Locale(tag)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
