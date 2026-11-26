package io.github.benjaamonti.dibs.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.core.content.edit
import java.util.Locale

/**
 * The app's language, chosen in Ajustes: "" follows the system, else a language tag ("es", "en").
 * SharedPreferences, not DataStore: it has to be read synchronously, before the activity's first frame.
 */
object AppLanguage {
    private const val PREFS = "app_language"
    private const val KEY = "tag"

    fun tag(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""

    fun setTag(context: Context, tag: String) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, tag) }

    /** The locale in force: the chosen one, else the system's. */
    fun locale(context: Context): Locale =
        tag(context).ifEmpty { null }?.let(Locale::forLanguageTag) ?: Resources.getSystem().configuration.locales[0]

    /** [base] with the chosen language applied; unchanged when following the system. */
    @SuppressLint("AppBundleLocaleChanges") // every language ships in the APK: app/build.gradle.kts turns off language splits
    fun wrap(base: Context): Context {
        if (tag(base).isEmpty()) return base
        val config = Configuration(base.resources.configuration).apply { setLocale(locale(base)) }
        return base.createConfigurationContext(config)
    }

    /** TMDB's language for titles and synopses: the app's, with a region (Spanish defaults to Argentina, as before). */
    fun tmdbLanguage(locale: Locale): String =
        if (locale.language == "es") "es-" + locale.country.ifEmpty { "AR" } else "en-" + locale.country.ifEmpty { "US" }
}

/** A user-facing message decided outside the UI, resolved in whatever language is on screen when shown. */
data class UiText(@StringRes val id: Int, val args: List<Any> = emptyList()) {
    fun resolve(context: Context): String = context.getString(id, *args.toTypedArray())
}
