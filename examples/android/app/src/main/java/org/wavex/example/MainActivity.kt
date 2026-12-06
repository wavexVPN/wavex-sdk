package org.wavex.example

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.wavex.mobile.Mobile

/** One screen: paste a device file (NAME.wavex), press Connect, watch the connection's numbers live. */
class MainActivity : Activity() {

    private lateinit var deviceFile: EditText
    private lateinit var status: TextView
    private lateinit var button: Button
    private lateinit var stats: LinearLayout
    private val rows = mutableMapOf<String, TextView>()
    private var state = Mobile.Disconnected

    private val ticker = Handler(Looper.getMainLooper())
    private var lastRx = 0L
    private var lastTx = 0L
    private val tick = object : Runnable {
        override fun run() { refresh(); ticker.postDelayed(this, 1000) }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER }
        deviceFile = EditText(this).apply {
            hint = "Paste the device file (NAME.wavex) here"
            typeface = Typeface.MONOSPACE
            textSize = 12f
            minLines = 6
            // adb shell am start -n org.wavex.example/.MainActivity --es device_file '…' fills it in for testing
            setText(intent.getStringExtra("device_file") ?: getSharedPreferences("wavex", MODE_PRIVATE).getString("device_file", ""))
        }
        button = Button(this).apply { setOnClickListener { toggle() } }
        stats = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.parseColor("#F1F4F9")) }
            for (label in listOf("Download", "Upload", "Connected for", "Gateway", "Tunnel IPv4", "Tunnel IPv6", "DNS", "Keys renewed")) {
                addView(row(label))
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(56), dp(20), dp(20))
            addView(status, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
            addView(deviceFile)
            addView(stats)
            addView(button, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        })
    }

    private fun row(label: String) = LinearLayout(this).apply {
        setPadding(0, dp(8), 0, dp(8))
        addView(TextView(context).apply { text = label; setTextColor(Color.GRAY) }, LinearLayout.LayoutParams(0, -2, 1f))
        val value = TextView(context).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.END }
        rows[label] = value
        addView(value, LinearLayout.LayoutParams(0, -2, 2f))
    }

    override fun onResume() {
        super.onResume()
        WavexVpnService.onState = { s, m -> runOnUiThread { show(s, m) } }
        WavexVpnService.last.let { (s, m) -> show(s, m) }
        ticker.post(tick)
    }

    override fun onPause() {
        WavexVpnService.onState = null
        ticker.removeCallbacks(tick)
        super.onPause()
    }

    private fun show(s: Long, message: String) {
        state = s
        status.text = message
        button.text = if (s == Mobile.Disconnected) "Connect" else "Disconnect"
        val up = s == Mobile.Connected || s == Mobile.Reconnecting
        stats.visibility = if (up) View.VISIBLE else View.GONE
        deviceFile.visibility = if (up) View.GONE else View.VISIBLE
        refresh()
    }

    /** Once a second: the client's numbers (speed is the change since the last second). */
    private fun refresh() {
        val c = WavexVpnService.client
        if (c == null || c.state() == Mobile.Disconnected) { lastRx = 0; lastTx = 0; return }
        val rx = c.rxBytes()
        val tx = c.txBytes()
        rows["Download"]!!.text = "${bytes(rx)} · ${bytes(rx - lastRx)}/s"
        rows["Upload"]!!.text = "${bytes(tx)} · ${bytes(tx - lastTx)}/s"
        lastRx = rx
        lastTx = tx
        val now = System.currentTimeMillis()
        rows["Connected for"]!!.text = duration(now - c.connectedAt())
        rows["Gateway"]!!.text = c.server()
        rows["Tunnel IPv4"]!!.text = c.tunnelIPv4()
        rows["Tunnel IPv6"]!!.text = c.tunnelIPv6().ifEmpty { "none (IPv6 blocked)" }
        rows["DNS"]!!.text = c.dns().replace(",", ", ")
        rows["Keys renewed"]!!.text = "${(now - c.lastHandshake()) / 1000} s ago"
    }

    private fun bytes(n: Long): String = when {
        n < 1024 -> "$n B"
        n < 1024 * 1024 -> "%.1f KB".format(n / 1024.0)
        n < 1024L * 1024 * 1024 -> "%.1f MB".format(n / 1048576.0)
        else -> "%.2f GB".format(n / 1073741824.0)
    }

    private fun duration(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    }

    private fun toggle() {
        if (state != Mobile.Disconnected) {
            startService(Intent(this, WavexVpnService::class.java).setAction(WavexVpnService.ACTION_DISCONNECT))
            return
        }
        // Android asks the user once to allow this app's VPN; null means it is already allowed
        val ask = VpnService.prepare(this)
        if (ask != null) startActivityForResult(ask, 1) else onActivityResult(1, RESULT_OK, null)
    }

    @Deprecated("Activity result API kept simple for the example")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1 || resultCode != RESULT_OK) return
        val connect = Intent(this, WavexVpnService::class.java)
            .setAction(WavexVpnService.ACTION_CONNECT)
            .putExtra(WavexVpnService.EXTRA_DEVICE_FILE, deviceFile.text.toString())
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(connect) else startService(connect)
    }
}
