package io.github.benjaamonti.dibs.notifications

import io.github.benjaamonti.dibs.data.AppLanguage
import io.github.benjaamonti.dibs.R
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benjaamonti.dibs.data.PendingRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What the user reads in the shade. Skips without the notification permission (it can't be granted from inside). */
@RunWith(AndroidJUnit4::class)
class NotificationsTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val manager = ctx.getSystemService(NotificationManager::class.java)
    private fun req(id: Long, title: String, reason: String) =
        PendingRequest(id = id, tmdbId = id.toInt(), mediaType = "movie", title = title, posterUrl = null, lastError = reason)

    @Before
    fun setUp() {
        assumeTrue("notification permission not granted", NotificationHelper.hasNotificationPermission(ctx))
        NotificationHelper.createNotificationChannel(ctx)
        manager.cancelAll()
    }

    @After
    fun tearDown() = manager.cancelAll()

    private val c get() = AppLanguage.wrap(ctx) // the language the helper writes in

    private fun shown() = manager.activeNotifications.associate {
        it.id to (it.notification.extras.getString(Notification.EXTRA_TITLE) to it.notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test
    fun oneRefusal_namesTheTitleAndReason() {
        NotificationHelper.showRefusedNotification(ctx, listOf(req(1, "Matrix", "403: Movie Quota exceeded.")))
        assertEquals(c.getString(R.string.refused_one, "Matrix") to c.getString(R.string.seerr_refused_reason, "403: Movie Quota exceeded."), shown().values.single())
    }

    @Test
    fun severalRefusals_andSent_showSideBySide() {
        NotificationHelper.showSyncSuccessNotification(ctx, 2)
        NotificationHelper.showRefusedNotification(ctx, listOf(req(1, "Matrix", "x"), req(2, "GoT", "y")))
        assertEquals(
            setOf(
                c.getString(R.string.app_name) to c.resources.getQuantityString(R.plurals.sent, 2, 2),
                c.resources.getQuantityString(R.plurals.refused_many, 2, 2) to c.getString(R.string.refused_many_body),
            ),
            shown().values.toSet()
        )
    }
}
