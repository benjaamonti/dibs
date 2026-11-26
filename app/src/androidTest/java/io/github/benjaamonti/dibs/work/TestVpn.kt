package io.github.benjaamonti.dibs.work

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.os.ParcelFileDescriptor

/** Split-tunnel VPN with no default route, like Tailscale without an exit node. Runs in the test APK's process. */
class TestVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra("on", false) == true) {
            // Pre-consented via `appops set <test pkg> ACTIVATE_VPN allow`, so prepare() needs no dialog.
            if (tun == null && prepare(this) == null) {
                tun = Builder().addAddress("10.99.0.1", 32).addRoute("10.99.0.0", 24).setSession("dibs-test").establish()
            }
        } else {
            // stopService alone won't do: the system keeps an established VPN service bound.
            tun?.close()
            tun = null
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        tun?.close()
        tun = null
    }
}

/** `am start -n <test pkg>/io.github.benjaamonti.dibs.work.TestVpnToggleActivity --ez on true|false` */
class TestVpnToggleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startService(Intent(this, TestVpnService::class.java).putExtra("on", intent.getBooleanExtra("on", false)))
        finish()
    }
}
