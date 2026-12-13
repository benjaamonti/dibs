package io.github.benjaamonti.dibs.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.*
import io.github.benjaamonti.dibs.data.AppDb
import io.github.benjaamonti.dibs.data.SeerrClient
import io.github.benjaamonti.dibs.data.loadConfig
import io.github.benjaamonti.dibs.notifications.NotificationHelper
import java.util.concurrent.TimeUnit

/** Adapter between WorkManager and syncQueue: reads config and network, notifies, arms what syncQueue asks for. */
class SendQueueWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val cfg = applicationContext.loadConfig()
        if (cfg.seerrUrl.isBlank()) return Result.success()

        val net = NetState(onWifi = Scheduler.onWifi(applicationContext), onVpn = Scheduler.onVpn(applicationContext))
        val dao = AppDb.get(applicationContext).dao()
        val seerr = SeerrClient(cfg.seerrUrl, cfg.seerrKey)
        val result = syncQueue(dao, seerr, cfg.wifiOnly, net, attempt = runAttemptCount)
        if (net.onWifi || !cfg.wifiOnly) {
            syncRemote(dao, seerr) // after sending, so what just went shows up
            syncWatchlist(dao, seerr)
        }
        if (result.sent > 0) {
            NotificationHelper.showSyncSuccessNotification(applicationContext, result.sent)
        }
        if (result.adjusted.isNotEmpty()) {
            NotificationHelper.showAdjustedNotification(applicationContext, result.adjusted)
        }
        if (result.newlyRefused.isNotEmpty()) {
            NotificationHelper.showRefusedNotification(applicationContext, result.newlyRefused)
        }
        result.waitFor.forEach { it.arm(applicationContext) }
        // Retry uses WorkManager's default backoff (exponential from 30 s) and keeps this work's network constraint.
        return if (result.retrySoon) Result.retry() else Result.success()
    }
}

object Scheduler {
    private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** On enqueue or app open. */
    fun runNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<SendQueueWorker>().setConstraints(net).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("send-now", ExistingWorkPolicy.REPLACE, req)
    }

    /** Safety net: every 15 min (minimum Android allows). */
    fun schedulePeriodic(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<SendQueueWorker>(15, TimeUnit.MINUTES).setConstraints(net).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("send-periodic", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun onWifi(ctx: Context) = activeHas(ctx, NetworkCapabilities.TRANSPORT_WIFI)
    fun onVpn(ctx: Context) = activeHas(ctx, NetworkCapabilities.TRANSPORT_VPN)

    private fun activeHas(ctx: Context, transport: Int): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(transport) == true
    }

    /*
     * Wake-ups below run the worker as soon as a network appears, even with the app killed: JobScheduler does the waiting.
     * Not ConnectivityManager PendingIntent callbacks: those are one-shot (released 5 s after the first delivery).
     */

    /** Wi-Fi connects (metered too), e.g. arriving home. Below API 28 JobScheduler falls back to "unmetered". */
    fun runOnWifi(ctx: Context) {
        val wifi = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) // Wi-Fi under an always-on VPN (Tailscale) counts too
            .build()
        runWhen(ctx, "send-on-wifi", Constraints.Builder().setRequiredNetworkRequest(wifi, NetworkType.UNMETERED).build())
    }

    /** A VPN connects, e.g. Tailscale reconnecting. Below API 28 JobScheduler can't tell VPNs apart, so it waits for any network. */
    fun runOnVpn(ctx: Context) {
        val vpn = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) // split tunnels (Tailscale without exit node) may lack it
            .build()
        runWhen(ctx, "send-on-vpn", Constraints.Builder().setRequiredNetworkRequest(vpn, NetworkType.CONNECTED).build())
    }

    /**
     * The VPN drops: that run happens off the VPN, so it arms [runOnVpn] and a Tailscale reconnect is caught
     * even if nothing else ran in between. Below API 28 it runs on any network (one extra run, no loop).
     */
    fun runOnVpnDrop(ctx: Context) {
        // A default request requires NOT_VPN, and JobScheduler checks the app's default network, which is the VPN while it's up.
        val noVpn = NetworkRequest.Builder().build()
        runWhen(ctx, "send-on-vpn-drop", Constraints.Builder().setRequiredNetworkRequest(noVpn, NetworkType.CONNECTED).build())
    }

    private fun runWhen(ctx: Context, name: String, constraints: Constraints) {
        val req = OneTimeWorkRequestBuilder<SendQueueWorker>().setConstraints(constraints).build()
        // KEEP: a woken run that still can't reach Seerr calls this again for itself; replacing would loop.
        WorkManager.getInstance(ctx).enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, req)
    }
}
