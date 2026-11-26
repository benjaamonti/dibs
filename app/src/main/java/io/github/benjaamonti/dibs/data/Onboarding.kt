package io.github.benjaamonti.dibs.data

import android.content.Context
import androidx.core.content.edit

/**
 * The first-run flow (notification permission, then setup) runs once. SharedPreferences, not DataStore: it decides
 * the first frame.
 */
object Onboarding {
    private const val PREFS = "onboarding"
    private const val KEY = "done"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun done(context: Context) = prefs(context).getBoolean(KEY, false)

    fun finish(context: Context) = prefs(context).edit { putBoolean(KEY, true) }

    /** Nothing configured yet. Something already set (e.g. updating from 1.0): straight into the app. */
    fun needsSetup(config: Config) = config.seerrUrl.isBlank() && config.seerrKey.isBlank() && config.tmdbToken.isBlank()
}
