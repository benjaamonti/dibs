package io.github.benjaamonti.dibs.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.AppLanguage
import io.github.benjaamonti.dibs.data.PendingRequest
import io.github.benjaamonti.dibs.work.Adjusted
import io.github.benjaamonti.dibs.ui.MainActivity

object NotificationHelper {
    const val CHANNEL_ID = "seerr_queue_sync_channel"
    private const val NOTIFICATION_ID = 1001
    private const val REFUSED_NOTIFICATION_ID = 1002
    private const val ADJUSTED_NOTIFICATION_ID = 1003

    /** Also renames the channel when the app's language changes (it runs on every launch). */
    fun createNotificationChannel(context: Context) {
        val ctx = AppLanguage.wrap(context)
        val channel = NotificationChannel(
            CHANNEL_ID,
            ctx.getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = ctx.getString(R.string.channel_description)
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showSyncSuccessNotification(context: Context, sentCount: Int) {
        val ctx = AppLanguage.wrap(context) // the worker's context follows the system; the user may have chosen otherwise
        notify(context, NOTIFICATION_ID, ctx.getString(R.string.app_name), ctx.resources.getQuantityString(R.plurals.sent, sentCount, sentCount))
    }

    /** [refused] carry their new reason in lastError. Its own id, so it doesn't replace a "sent" notification. */
    fun showRefusedNotification(context: Context, refused: List<PendingRequest>) {
        val ctx = AppLanguage.wrap(context)
        val (title, text) = if (refused.size == 1) {
            ctx.getString(R.string.refused_one, refused[0].title) to ctx.getString(R.string.seerr_refused_reason, refused[0].lastError.orEmpty())
        } else {
            ctx.resources.getQuantityString(R.plurals.refused_many, refused.size, refused.size) to ctx.getString(R.string.refused_many_body)
        }
        notify(context, REFUSED_NOTIFICATION_ID, title, text)
    }

    /** Sent, but with a profile, folder or tags Seerr no longer has. Its own id: it doesn't replace the others. */
    fun showAdjustedNotification(context: Context, adjusted: List<Adjusted>) {
        val ctx = AppLanguage.wrap(context)
        val (title, text) = if (adjusted.size == 1) {
            val a = adjusted[0]
            val lines = buildList {
                if (a.profileReset) add(ctx.getString(R.string.adjusted_profile))
                if (a.folderReset) add(ctx.getString(R.string.adjusted_folder))
                if (a.tagsRemoved > 0) add(ctx.resources.getQuantityString(R.plurals.adjusted_tags, a.tagsRemoved, a.tagsRemoved))
            }
            ctx.getString(R.string.adjusted_one, a.request.title) to lines.joinToString("\n")
        } else {
            ctx.resources.getQuantityString(R.plurals.adjusted_many, adjusted.size, adjusted.size) to ctx.getString(R.string.adjusted_many_body)
        }
        notify(context, ADJUSTED_NOTIFICATION_ID, title, text)
    }

    private fun notify(context: Context, id: Int, title: String, text: String) {
        if (!hasNotificationPermission(context)) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)) // a refusal reason can be long
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Ignored if permission was revoked in background
        }
    }
}
