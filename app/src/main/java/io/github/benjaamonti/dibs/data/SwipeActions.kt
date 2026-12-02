package io.github.benjaamonti.dibs.data

import android.content.Context
import androidx.core.content.edit

/** What swiping a Seerr request does. Both act on the server, so by default the app asks first. */
enum class SwipeAction { NONE, DELETE_REQUEST, REMOVE_MEDIA }

/**
 * The action for each swipe direction on the Requests tab, chosen in Settings. [left] = the finger moves to the left.
 * SharedPreferences, like AppLanguage: read synchronously when the screen is drawn.
 */
object SwipeActions {
    private const val PREFS = "swipe_actions"

    fun get(context: Context, left: Boolean): SwipeAction {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(left), null)
        return SwipeAction.entries.firstOrNull { it.name == saved } ?: if (left) SwipeAction.DELETE_REQUEST else SwipeAction.NONE
    }

    fun set(context: Context, left: Boolean, action: SwipeAction) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(key(left), action.name) }

    /** Whether [action] asks before acting (Settings; on unless turned off). */
    fun confirms(context: Context, action: SwipeAction): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("confirm_${action.name}", true)

    fun setConfirms(context: Context, action: SwipeAction, ask: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("confirm_${action.name}", ask) }

    private fun key(left: Boolean) = if (left) "left" else "right"
}
