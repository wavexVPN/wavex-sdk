# WAVEX SDK for Android

Add a WAVEX VPN connection to your Android app in about 15 minutes: a few lines of Kotlin in a `VpnService`, and the
SDK does the protocol.

| | |
|---|---|
| **Library** | `io.github.wavexvpn:wavex-android` on Maven Central (Java/Kotlin package `org.wavex.mobile`) |
| **Android** | 7.0 (API 24) and newer: phones, tablets, Android TV, Chromebooks |
| **CPUs** | arm64-v8a, armeabi-v7a, x86_64, x86 |
| **Size in your app** | about 2 MB per CPU type, so about 2 MB per download from Google Play |
| **Version** | 1.0.0, tested on Android 13 (Samsung Galaxy Note20 Ultra) |

**What the SDK does for you:**
- **Connects in one round trip** with a post-quantum handshake (X25519 + ML-KEM-768).
- **Stays connected on bad networks:** it switches to small packets on networks that drop large ones.
- **Keeps the connection healthy:** it rekeys every two minutes and sends keepalives.
- **Recovers by itself:** it notices within seconds when the gateway stops answering and reconnects.
- **Roams without a new handshake** when the phone moves between Wi-Fi and mobile data.

**What your app does:**
- shows a screen and asks the user's permission for the VPN;
- builds the VPN interface when the SDK says how;
- keeps a foreground service running while connected.

---

## Contents

1. [Quick start](#quick-start)
2. [The VPN service, in full](#the-vpn-service-in-full)
3. [Device files and keys](#device-files-and-keys)
4. [Connection states](#connection-states)
5. [Always-on VPN and the kill switch](#always-on-vpn-and-the-kill-switch)
6. [App size](#app-size)
7. [Publishing on Google Play](#publishing-on-google-play)
8. [API reference](#api-reference)
9. [Troubleshooting](#troubleshooting)

The [example app](../examples/android) is all of this in two Kotlin files: build it and connect in a few minutes.

---

## Quick start

### 1. Add the library

The SDK is on **Maven Central**, which every Android project already uses:

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.wavexvpn:wavex-android:1.0.0")
}
```

<details>
<summary>Without Maven: the .aar file</summary>

Download `wavex-sdk-<version>-android.zip` from the [releases](https://github.com/wavexVPN/wavex-sdk/releases), check
its SHA-256 against `SHA256SUMS`, copy `wavex.aar` to `app/libs/`, and use `implementation(files("libs/wavex.aar"))`.
</details>

Nothing else to set up: the library brings its own R8/ProGuard rules, so release builds with `isMinifyEnabled = true`
keep what the SDK needs.

### 2. Declare the service

```xml
<!-- AndroidManifest.xml -->
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SYSTEM_EXEMPTED" />

<application …>
    <service
        android:name=".MyVpnService"
        android:exported="false"
        android:foregroundServiceType="systemExempted"
        android:permission="android.permission.BIND_VPN_SERVICE">
        <intent-filter>
            <action android:name="android.net.VpnService" />
        </intent-filter>
    </service>
</application>
```

`BIND_VPN_SERVICE` means only Android itself can bind to your service. Android 14 and later need the
`systemExempted` foreground-service type, which VPN apps are allowed to use.

### 3. Connect

```kotlin
val client = Mobile.newClient(deviceFile, "Android 15 · MyApp 1.0", true, vpn, listener)
client.connect(15_000)   // blocks until connected, or throws with a sentence you can show
// …
client.disconnect()
```

`vpn` connects the SDK to Android's `VpnService.Builder` in eight lines, as shown in the next section.

### 4. Ask the user once

Android asks the user to allow your app's VPN once. After that, `prepare` returns `null`:

```kotlin
val ask = VpnService.prepare(this)
if (ask != null) startActivityForResult(ask, REQUEST_VPN)    // then start your service in onActivityResult
else startForegroundService(Intent(this, MyVpnService::class.java).setAction(ACTION_CONNECT))
```

---

## The VPN service, in full

This is the whole integration. It's the [example app's service](../examples/android/app/src/main/java/org/wavex/example/WavexVpnService.kt)
with the notification code left out.

```kotlin
class MyVpnService : VpnService() {

    private val worker = Executors.newSingleThreadExecutor()   // the SDK's calls block: never on the main thread
    private var client: Client? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> connect(loadDeviceFile())
            ACTION_DISCONNECT -> worker.execute { client?.disconnect(); client = null }
            else -> connect(loadDeviceFile())   // Android started it: always-on VPN
        }
        return START_NOT_STICKY
    }

    private fun connect(deviceFile: String) {
        startForeground(1, notification("Connecting…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        worker.execute {
            try {
                client?.disconnect()
                client = Mobile.newClient(deviceFile, "Android ${Build.VERSION.RELEASE} · MyApp 1.0", true, vpn, listener)
                    .also { it.connect(15_000) }
            } catch (e: Exception) {
                showError(e.message)   // e.g. "the WAVEX gateway did not answer"
                stopSelf()
            }
        }
    }

    // What the SDK needs from Android
    private val vpn = object : Vpn {
        // Keep the SDK's own socket to the gateway outside the VPN
        override fun protect(fd: Long) = this@MyVpnService.protect(fd.toInt())

        // Build the VPN interface with the settings the gateway gave, and hand its descriptor to the SDK
        override fun establish(ipv4: String, ipv6: String, dns: String, mtu: Long): Long {
            val b = Builder().setSession("MyApp").setMtu(mtu.toInt())
                .addAddress(ipv4, 32).addRoute("0.0.0.0", 0)
            if (ipv6.isNotEmpty()) b.addAddress(ipv6, 128).addRoute("::", 0)
            dns.split(',').filter { it.isNotBlank() }.forEach { b.addDnsServer(it) }
            return b.establish()!!.detachFd().toLong()   // the SDK owns the descriptor from here
        }
    }

    private val listener = object : Listener {
        override fun onState(state: Long, message: String) {
            // called on an SDK thread: post to the main thread before touching views
            when (state) {
                Mobile.Connected -> updateNotification("Connected")
                Mobile.Reconnecting -> updateNotification("Reconnecting…")
                Mobile.Disconnected -> stopSelf()
            }
        }
    }

    override fun onRevoke() {   // another VPN app took over, or the user switched yours off in Settings
        worker.execute { client?.disconnect(); client = null; stopSelf() }
    }
}
```

**Why each part matters:**
- **`protect`:** without it, the SDK's packets to the gateway would go into the VPN they create, and loop.
- **IPv6:** when the gateway offers no IPv6, `ipv6` is `""`. If you add no IPv6 address, Android **blocks IPv6**
  while your VPN is up, so nothing leaks around the tunnel.
- **`detachFd`:** the SDK closes the descriptor when it disconnects, and Android then removes the VPN with its routes
  and DNS. Don't close it yourself.
- **Your own app's traffic** (your API calls, for example) goes through the VPN too. To keep a connection outside,
  call `protect` on its socket, or `Builder.addDisallowedApplication(packageName)` for the whole app.

---

## Device files and keys

A **device file** (`NAME.wavex`) is the JSON a WAVEX gateway writes when you allow a device:

```bash
sudo wavex-gateway add phone          # writes phone.wavex: this device's key, the gateway's address and key
```

```json
{"name": "phone", "private_key": "…", "server": "203.0.113.7:51900", "server_key": "…"}
```

You can give it to your app however suits you: a QR code, a download from your backend, the Android share sheet, or a
file picker. It holds a **private key**, so store it encrypted, for example with the Android Keystore or Jetpack
Security's `EncryptedFile`.

**Better for production: the key never leaves the phone.**

```kotlin
val priv = Mobile.newPrivateKey()          // make it on the device; store it encrypted
val pub = Mobile.publicKey(priv)           // send only this to your backend
// your backend runs:  wavex-gateway add phone -key <pub>
val client = Mobile.newClientWithKeys("203.0.113.7:51900", serverKey, priv, "phone", info, true, vpn, listener)
```

The key is an X25519 key, so the same key can also be the device's WireGuard key if your app speaks both.

---

## Connection states

```
 Disconnected ──connect()──▶ Connecting ──handshake──▶ Connected
       ▲                                                 │   ▲
       │                                  gateway silent │   │ answered again
       │                                                 ▼   │
       └──────────────disconnect()──────────────────── Reconnecting
```

| State | Constant | What to show |
|---|---|---|
| Disconnected | `Mobile.Disconnected` | "Not connected", or the error message |
| Connecting | `Mobile.Connecting` | "Connecting…" |
| Connected | `Mobile.Connected` | "Connected", with live numbers: see [Live statistics](#live-statistics) |
| Reconnecting | `Mobile.Reconnecting` | "Reconnecting…": the gateway stopped answering, the SDK is trying again |

`Listener.onState` also gives a `message` you can show as it is.

### Live statistics

Read the client once a second while your screen is visible. The [example app](../examples/android) shows all of these:

```kotlin
val rx = client.rxBytes(); val tx = client.txBytes()
download.text = "${format(rx)} · ${format(rx - lastRx)}/s"      // total and speed
upload.text = "${format(tx)} · ${format(tx - lastTx)}/s"
lastRx = rx; lastTx = tx
connectedFor.text = elapsed(System.currentTimeMillis() - client.connectedAt())
gateway.text = client.server()          // 203.0.113.7:51900
address.text = client.tunnelIPv4()      // 10.69.0.8, and client.tunnelIPv6()
dns.text = client.dns()                 // 1.1.1.1,9.9.9.9
```

**You don't need to handle network changes.** When the phone moves between Wi-Fi and mobile data, the connection
carries on from the new address without a new handshake.

---

## Always-on VPN and the kill switch

Android has the kill switch built in: **Settings › Network › VPN › your app › Always-on VPN** and **Block connections
without VPN**. You can send users there with `startActivity(Intent(Settings.ACTION_VPN_SETTINGS))`.

With always-on, **Android starts your service itself** (at boot, and after it stops). The intent then has no action
of yours, so connect with the saved device file. That's the `else` branch in the service above. While the connection
is down, the kill switch blocks every app except your sockets that `protect` keeps outside, so the SDK can still reach
the gateway.

---

## App size

The library carries native code for four CPU types, about 2 MB each. Every phone needs only one:
- **Google Play:** publish an **Android App Bundle** (`./gradlew bundleRelease`). Play delivers to each phone only its
  own CPU type, so the SDK adds about 2 MB to the download.
- **Your own APK downloads:** build one APK per CPU type:

```kotlin
android {
    splits {
        abi { isEnable = true; reset(); include("arm64-v8a", "armeabi-v7a"); isUniversalApk = false }
    }
}
```

`arm64-v8a` covers almost all phones from the last eight years.

---

## Publishing on Google Play

- **VPN declaration:** in Play Console, apps that use `VpnService` fill in the VPN declaration (App content › VPN
  service). Say what the VPN is for, that traffic goes to your WAVEX gateways, and what you do or don't log.
- **Foreground service:** declare `systemExempted`, as in step 2, and show an ongoing notification while connected.
- **Privacy policy:** required for VPN apps. Say what the gateway's operator sees: the device's name, the `device_info`
  you pass, its public key, its address, and traffic totals.

---

## API reference

Everything is in `org.wavex.mobile`. Go's `int` is a Kotlin `Long`. A Go `error` is thrown as an `Exception` whose
message you can show.

### `Mobile` (static)

| Call | Returns | What it does |
|---|---|---|
| `newClient(deviceFile, deviceInfo, routeAll, vpn, listener)` | `Client` | A connection from a device file's JSON. `deviceInfo` is shown to the gateway's operator, e.g. `"Android 15 · MyApp 1.0"`. `routeAll = true` sends all traffic through the tunnel; `false` only the tunnel's own network. |
| `newClientWithKeys(server, serverKey, privateKey, name, deviceInfo, routeAll, vpn, listener)` | `Client` | The same from separate parts: `server` as `host:port`, keys in base64. |
| `newPrivateKey()` | `String` | A new device key (base64). |
| `publicKey(privateKey)` | `String` | Its public half, to register with `wavex-gateway add NAME -key …`. |
| `Version` | `String` | The SDK's version, e.g. `"1.0.0"`. |
| `Disconnected`, `Connecting`, `Connected`, `Reconnecting` | `Long` | The states. |

### `Client`

| Call | What it does |
|---|---|
| `connect(timeoutMs)` | Handshakes, builds the VPN through your `Vpn`, and returns once connected. **Blocks**: call it on a background thread. `0` means 30 seconds. Throws if it can't connect. |
| `disconnect()` | Closes the connection and the VPN interface. Safe to call twice. |
| `state()` | One of the state constants. |
| `tunnelIPv4()`, `tunnelIPv6()` | This device's addresses inside the tunnel, or `""` (no IPv6 from the gateway, or not connected). |
| `server()` | The gateway, `host:port`. |
| `dns()` | The tunnel's DNS servers, comma-separated. |
| `rxBytes()`, `txBytes()` | Traffic since connecting: downloaded and uploaded bytes. For speed, read them once a second and subtract. |
| `connectedAt()` | When the connection came up, in Unix milliseconds (`0` when not connected). |
| `lastHandshake()` | When the keys were last renewed, in Unix milliseconds. They renew every two minutes. |

After `connect` returns, the client keeps itself up until `disconnect`: it reconnects when the gateway restarts and
carries on across network changes.

### `Vpn` (you implement it)

| Method | Do this |
|---|---|
| `protect(fd: Long): Boolean` | `return VpnService.protect(fd.toInt())` |
| `establish(ipv4, ipv6, dns, mtu): Long` | Build the interface with `VpnService.Builder` and return `establish()!!.detachFd()`. `ipv6` may be `""`. `dns` is comma-separated. Throw if it fails. |

### `Listener` (you implement it)

| Method | When |
|---|---|
| `onState(state: Long, message: String)` | Every change of state, on an SDK thread. |

---

## Troubleshooting

| You see | Cause and fix |
|---|---|
| `the WAVEX gateway did not answer` | The gateway's UDP port (51900 by default) is blocked or wrong. Check the gateway is running (`wavex-gateway status`) and that the firewall or cloud security group allows UDP. |
| `not a WAVEX device file` | The text isn't the JSON from `wavex-gateway add`. Watch for stray characters when it's pasted. |
| `the device file has no private key` | The file was made with `add -key`: connect with `newClientWithKeys` and the device's own key. |
| `The VPN permission was withdrawn` | The user turned your VPN off, or another VPN app took over. Call `VpnService.prepare` again. |
| `UnsatisfiedLinkError` or `ClassNotFoundException` in release builds | Your own R8 rules removed the SDK's classes: make sure nothing overrides `-keep class org.wavex.** { *; }` and `-keep class go.** { *; }`. |
| Connected, but no websites load | Usually DNS: add the `dns` servers to the Builder. With a custom DNS app, exclude it with `addDisallowedApplication`. |
| `ForegroundServiceTypeException` on Android 14+ | Declare `foregroundServiceType="systemExempted"` and its permission (step 2), and pass the type to `startForeground`. |

To check a connection from your computer: `adb shell ip addr show tun0`, and `adb shell curl -s https://api.ipify.org`
should print the gateway's IP.

---

## Licence and support

Free to use for building apps that connect to WAVEX gateways. Questions and bugs:
[Issues](https://github.com/wavexVPN/wavex-sdk/issues). Security reports:
[WAVEX security policy](https://github.com/wavexVPN/wavex/security/policy).
