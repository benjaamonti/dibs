package io.github.benjaamonti.dibs.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities.TRANSPORT_CELLULAR
import android.net.NetworkCapabilities.TRANSPORT_WIFI
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** "Solo Wi-Fi" gate on a real device: toggles Wi-Fi through the shell, mobile data stays on. */
@RunWith(AndroidJUnit4::class)
class OnWifiTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val cm = ctx.getSystemService(ConnectivityManager::class.java)

    @After
    fun restoreWifi() = setWifi(true)

    @Test
    fun followsTheActiveNetwork() {
        setWifi(true)
        assertTrue("Wi-Fi up but onWifi() is false", waitUntil { Scheduler.onWifi(ctx) })
        setWifi(false)
        assertTrue("on mobile data but onWifi() is true", waitUntil { has(TRANSPORT_CELLULAR) && !Scheduler.onWifi(ctx) })
    }

    private fun setWifi(on: Boolean) {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("svc wifi ${if (on) "enable" else "disable"}")
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() } // waits for the command to finish
        assertTrue("Wi-Fi didn't turn ${if (on) "on" else "off"}", waitUntil { has(TRANSPORT_WIFI) == on })
    }

    private fun has(transport: Int) =
        @Suppress("DEPRECATION") cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(transport) == true }

    private fun waitUntil(timeoutMs: Long = 30_000, cond: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (cond()) return true
            SystemClock.sleep(250)
        }
        return cond()
    }
}
