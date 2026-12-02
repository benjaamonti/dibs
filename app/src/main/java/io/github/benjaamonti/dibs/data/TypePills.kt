package io.github.benjaamonti.dibs.data

import android.content.Context
import androidx.core.content.edit

/** Whether posters and cards show the MOVIE / SERIES pill (Settings; shown unless turned off). Read before the first frame. */
object TypePills {
    private const val PREFS = "display"

    fun shown(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("type_pill", true)

    fun set(context: Context, shown: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("type_pill", shown) }
}
