package io.github.benjaamonti.dibs.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities.TRANSPORT_VPN
import android.net.NetworkCapabilities.TRANSPORT_WIFI
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.benjaamonti.dibs.data.loadConfig
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real WorkManager + JobScheduler: an armed wake-up must wait for its network and run as soon as it appears.
 * Toggles Wi-Fi and a test VPN (see TestVpn.kt) through the shell.
 */
@RunWith(AndroidJUnit4::class)
class WakeUpTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val cm = ctx.getSystemService(ConnectivityManager::class.java)
    private val wm = WorkManager.getInstance(ctx)

    @Before
    fun setUp() {
        // The woken worker is the real one: with no Seerr URL it returns at once, so no server is ever contacted.
        assumeTrue("the app has a Seerr URL configured, skipping", runBlocking { ctx.loadConfig().seerrUrl.isBlank() })
        shell("appops set $TEST_PKG ACTIVATE_VPN allow")
    }

    @After
    fun tearDown() {
        setVpn(false)
        setWifi(true)
    }

    @Test
    fun wifiConnecting_runsTheWorker() {
        setWifi(false)
        assertWokenBy("send-on-wifi", arm = { Scheduler.runOnWifi(ctx) }, connect = { setWifi(true) })
    }

    @Test
    fun vpnConnecting_runsTheWorker() {
        setVpn(false)
        assertWokenBy("send-on-vpn", arm = { Scheduler.runOnVpn(ctx) }, connect = { setVpn(true) })
        assertTrue("VPN up but onVpn() is false", Scheduler.onVpn(ctx))
    }

    @Test
    fun meteredWifiConnecting_runsTheWorker() {
        assumeTrue("needs the emulator's $EMULATOR_WIFI", EMULATOR_WIFI in shell("cmd netpolicy list wifi-networks"))
        shell("cmd netpolicy set metered-network $EMULATOR_WIFI true")
        try {
            setWifi(false)
            assertWokenBy("send-on-wifi", arm = { Scheduler.runOnWifi(ctx) }, connect = { setWifi(true) })
        } finally {
            shell("cmd netpolicy set metered-network $EMULATOR_WIFI undefined") // back to the system's own guess
        }
    }

    @Test
    fun vpnDropping_runsTheWorker() {
        setVpn(true)
        assertWokenBy("send-on-vpn-drop", arm = { Scheduler.runOnVpnDrop(ctx) }, connect = { setVpn(false) })
    }

    private fun assertWokenBy(name: String, arm: () -> Unit, connect: () -> Unit) {
        wm.cancelUniqueWork(name).result.get()
        wm.pruneWork().result.get()
        arm()
        SystemClock.sleep(5_000)
        assertEquals("$name ran before its network appeared", WorkInfo.State.ENQUEUED, state(name))
        connect()
        assertTrue("$name didn't run after its network appeared", waitUntil(60_000) { state(name) == WorkInfo.State.SUCCEEDED })
    }

    private fun state(name: String) = wm.getWorkInfosForUniqueWork(name).get().lastOrNull()?.state

    // ---------- helpers ----------

    private fun shell(cmd: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().decodeToString() } // waits for the command
    }

    private fun has(transport: Int) =
        @Suppress("DEPRECATION") cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(transport) == true }

    private fun setWifi(on: Boolean) {
        shell("svc wifi ${if (on) "enable" else "disable"}")
        assertTrue("Wi-Fi didn't turn ${if (on) "on" else "off"}", waitUntil { has(TRANSPORT_WIFI) == on })
    }

    private fun setVpn(on: Boolean) {
        shell("am start -W -n $TEST_PKG/${TestVpnToggleActivity::class.java.name} --ez on $on")
        assertTrue("test VPN didn't turn ${if (on) "on" else "off"}", waitUntil { has(TRANSPORT_VPN) == on })
    }

    private fun waitUntil(timeoutMs: Long = 30_000, cond: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (cond()) return true
            SystemClock.sleep(250)
        }
        return cond()
    }

    private companion object {
        const val TEST_PKG = "io.github.benjaamonti.dibs.test"
        const val EMULATOR_WIFI = "AndroidWifi"
    }
}
