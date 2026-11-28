package app.opah.tv

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import app.opah.tv.data.SettingsRepository
import app.opah.tv.data.model.LanguagePreference
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Applies the user's language choice app-wide without AppCompat.
 *
 * The choice is stored in the DataStore settings (see [SettingsRepository]) as
 * a [LanguagePreference]. When it is [LanguagePreference.SYSTEM] the device
 * language is used; otherwise the app's resources are loaded from values/
 * (English) or values-zh/ (Simplified Chinese) regardless of the system
 * language. The locale is applied by wrapping the base context
 * configuration, which works on API 30 (the Shield and the emulator).
 */
object LocaleHelper {

    fun localeFor(preference: LanguagePreference): Locale? = when (preference) {
        LanguagePreference.SYSTEM -> null
        LanguagePreference.ENGLISH -> Locale.ENGLISH
        LanguagePreference.CHINESE -> Locale.SIMPLIFIED_CHINESE
    }

    /** Returns [context] wrapped with [preference]'s locale, or [context] unchanged for SYSTEM. */
    fun wrapContext(context: Context, preference: LanguagePreference): Context {
        val locale = localeFor(preference) ?: return context
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        // setLocales (API 24+) keeps the full locale list consistent; setLocale alone
        // is enough for resource resolution, but keep both in sync for correctness.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(android.os.LocaleList(locale))
        }
        return context.createConfigurationContext(config)
    }

    /**
     * Reads the saved language preference synchronously. Used from
     * attachBaseContext so the locale is applied before any UI is inflated
     * (no flash in the wrong language). Falls back to SYSTEM on any failure.
     */
    fun readSavedPreference(context: Context): LanguagePreference {
        return try {
            runBlocking {
                SettingsRepository(context.applicationContext).settings.first().languagePreference
            }
        } catch (_: Exception) {
            LanguagePreference.SYSTEM
        }
    }

    /** Applies the saved language preference to [context] and returns the wrapped context. */
    fun wrapContextWithSavedPreference(context: Context): Context =
        wrapContext(context, readSavedPreference(context))
}
