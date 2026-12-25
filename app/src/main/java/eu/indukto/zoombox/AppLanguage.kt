package eu.indukto.zoombox

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Resilient per-app language switcher (`English` ↔ `Bahasa Indonesia`):
 * - Primary (Android 13+ / API 33+): official `LocaleManager`
 * - Backup (Android 10–12 OR OEM ROMs where LocaleManager throws/returns null):
 *   `SharedPreferences` + `Configuration.setLocale` + `activity.recreate()`
 */
enum class AppLanguage(val tag: String, val label: String) {
    ENGLISH("en", "English"),
    INDONESIAN("id", "Indonesia");

    companion object {
        private const val PREFS = "zoombox_lang_prefs"
        private const val KEY_LANG = "app_language_tag"
        private const val KEY_LANG_MIGRATED_V342 = "lang_migrated_v342"

        fun fromTag(tag: String?): AppLanguage = when {
            tag?.startsWith("id", ignoreCase = true) == true ||
                tag?.startsWith("in", ignoreCase = true) == true -> INDONESIAN
            else -> ENGLISH
        }

        fun getCurrent(context: Context): AppLanguage {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val fromSystem = runCatching {
                    val lm = context.getSystemService(LocaleManager::class.java)
                    val appLocales = lm?.applicationLocales
                    if (appLocales != null && !appLocales.isEmpty) {
                        fromTag(appLocales.get(0)?.language)
                    } else null
                }.getOrNull()
                if (fromSystem != null) return fromSystem
            }
            val saved = runCatching {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_LANG, null)
            }.getOrNull()
            return if (saved != null) fromTag(saved) else INDONESIAN
        }

        fun apply(context: Context, language: AppLanguage) {
            runCatching {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LANG, language.tag)
                    .apply()
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val appliedViaSystem = runCatching {
                    val lm = context.getSystemService(LocaleManager::class.java) ?: return@runCatching false
                    lm.applicationLocales = LocaleList.forLanguageTags(language.tag)
                    true
                }.getOrDefault(false)
                if (appliedViaSystem) return
            }

            // Backup path for API 29-32 and OEMs where LocaleManager fails
            runCatching {
                val locale = Locale.forLanguageTag(language.tag)
                Locale.setDefault(locale)
                val res = context.resources
                val config = Configuration(res.configuration)
                config.setLocale(locale)
                @Suppress("DEPRECATION")
                res.updateConfiguration(config, res.displayMetrics)
                findActivity(context)?.recreate()
            }
        }

        fun wrapContext(base: Context): Context {
            val prefs = runCatching { base.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()
            if (prefs != null && !prefs.getBoolean(KEY_LANG_MIGRATED_V342, false)) {
                prefs.edit()
                    .putString(KEY_LANG, INDONESIAN.tag)
                    .putBoolean(KEY_LANG_MIGRATED_V342, true)
                    .apply()
            }
            val saved = prefs?.getString(KEY_LANG, INDONESIAN.tag) ?: INDONESIAN.tag
            return runCatching {
                val locale = Locale.forLanguageTag(saved)
                Locale.setDefault(locale)
                val config = Configuration(base.resources.configuration)
                config.setLocale(locale)
                base.createConfigurationContext(config)
            }.getOrDefault(base)
        }

        private fun findActivity(context: Context): Activity? {
            var cur: Context? = context
            while (cur is ContextWrapper) {
                if (cur is Activity) return cur
                cur = cur.baseContext
            }
            return null
        }
    }
}
