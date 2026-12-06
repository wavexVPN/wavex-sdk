package org.wavex.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import java.util.concurrent.Executors
import org.wavex.mobile.Client
import org.wavex.mobile.Listener
import org.wavex.mobile.Mobile
import org.wavex.mobile.Vpn

/** The VPN: connects with the WAVEX SDK and keeps the connection while the app is in the background. */
class WavexVpnService : VpnService() {

    companion object {
        const val ACTION_CONNECT = "org.wavex.example.CONNECT"
        const val ACTION_DISCONNECT = "org.wavex.example.DISCONNECT"
        const val EXTRA_DEVICE_FILE = "device_file"

        /** The screen listens here (state is one of Mobile.Disconnected, Connecting, Connected, Reconnecting). */
        @Volatile var onState: ((state: Long, message: String) -> Unit)? = null
        @Volatile var last: Pair<Long, String> = Mobile.Disconnected to "Not connected"
            private set

        /** The live connection, for its numbers (traffic, addresses); null when not connected. */
        @Volatile var client: Client? = null
            private set
    }

    private val worker = Executors.newSingleThreadExecutor() // the SDK's calls block: never on the main thread

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> connect(intent.getStringExtra(EXTRA_DEVICE_FILE).orEmpty())
            ACTION_DISCONNECT -> worker.execute { disconnect() }
            // started by Android itself (always-on VPN): connect with the last device file
            else -> saved()?.let { connect(it) } ?: stopSelf()
        }
        return START_NOT_STICKY
    }

    // shortcut: plain SharedPreferences; a real app keeps the device file (it holds a private key) encrypted
    private fun saved() = getSharedPreferences("wavex", MODE_PRIVATE).getString("device_file", null)

    private fun connect(deviceFile: String) {
        getSharedPreferences("wavex", MODE_PRIVATE).edit().putString("device_file", deviceFile).apply()
        showNotification("Connecting…")
        worker.execute {
            disconnect()
            try {
                val info = "Android ${Build.VERSION.RELEASE} · WAVEX example 1.0"
                val c = Mobile.newClient(deviceFile, info, true, vpn, listener)
                client = c
                c.connect(15_000) // returns once connected; throws with a readable message otherwise
            } catch (e: Exception) {
                report(Mobile.Disconnected, e.message ?: "Could not connect")
                client = null
                stopSelf()
            }
        }
    }

    private fun disconnect() {
        client?.disconnect()
        client = null
    }

    /** What the SDK needs from Android: keep its socket outside the VPN, and build the VPN interface. */
    private val vpn = object : Vpn {
        override fun protect(fd: Long): Boolean = this@WavexVpnService.protect(fd.toInt())

        override fun establish(ipv4: String, ipv6: String, dns: String, mtu: Long): Long {
            val b = Builder()
                .setSession("WAVEX")
                .setMtu(mtu.toInt())
                .addAddress(ipv4, 32)
                .addRoute("0.0.0.0", 0)
            if (ipv6.isNotEmpty()) b.addAddress(ipv6, 128).addRoute("::", 0)
            // with no IPv6 address, Android blocks IPv6 while the VPN is up, so it can't leak around the tunnel
            dns.split(',').filter { it.isNotBlank() }.forEach { b.addDnsServer(it) }
            val tun = b.establish() ?: throw IllegalStateException("The VPN permission was withdrawn")
            return tun.detachFd().toLong() // the SDK owns the descriptor from here
        }
    }

    private val listener = object : Listener {
        override fun onState(state: Long, message: String) {
            report(state, message)
            when (state) {
                Mobile.Connected -> showNotification("Connected")
                Mobile.Reconnecting -> showNotification("Reconnecting…")
                Mobile.Disconnected -> stopSelf()
            }
        }
    }

    private fun report(state: Long, message: String) {
        last = state to message
        onState?.invoke(state, message)
    }

    private fun showNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("vpn", "VPN", NotificationManager.IMPORTANCE_LOW))
        }
        val n = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "vpn") else Notification.Builder(this))
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("WAVEX")
            .setContentText(text)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        } else {
            startForeground(1, n)
        }
    }

    override fun onRevoke() { // another VPN app took over, or the user turned this one off in Settings
        worker.execute { disconnect(); stopSelf() }
    }

    override fun onDestroy() {
        worker.execute { disconnect() }
        worker.shutdown()
        super.onDestroy()
    }
}
