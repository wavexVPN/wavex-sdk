# WAVEX SDK

**Open Networking. Private by Design.**

Add a [WAVEX](https://github.com/wavexVPN/wavex) VPN connection to your own app. You write the screens; the SDK does the
protocol:
- **Post-quantum handshake** (X25519 + ML-KEM-768), connected in one round trip.
- **Roams between networks** without a new handshake.
- **Survives difficult networks:** it falls back to small packets where large ones are dropped.
- **Recovers by itself** when the gateway restarts or stops answering.
- **No leaks:** DNS and IPv6 stay inside the tunnel, with a kill switch.

## Choose your platform

| Platform | Library | Guide | Status |
|---|---|---|---|
| **Android** 7.0+ | `io.github.wavexvpn:wavex-android` on Maven Central (Kotlin / Java) | [**Android guide**](docs/android.md) · [example app](examples/android) | **1.0.0** · [download](https://github.com/wavexVPN/wavex-sdk/releases/tag/v1.0.0) |
| **Windows** 10 / 11, x64 | `wavex.dll` (C API: C, C++, C#, Rust, Python, Delphi, Flutter FFI) | [**Windows guide**](docs/windows.md) · [examples](examples) | Preview · [download](https://github.com/wavexVPN/wavex-sdk/releases/tag/v0.1.0) |
| iOS, macOS | NetworkExtension | | Planned |
| Linux | | the [`wavex` command](https://github.com/wavexVPN/wavex/tree/main/cli) today | Planned |

## How it fits together

```
 your app ──▶ WAVEX SDK ══ encrypted UDP ══▶ WAVEX gateway ──▶ the internet
  (screens)   (protocol, keys,               (yours, or a provider's:
               reconnecting)                  "wavex-gateway add NAME" allows a device)
```

1. **Run a gateway:** [one command on a Linux server](https://github.com/wavexVPN/wavex#run-your-own-server).
2. **Allow a device:** `sudo wavex-gateway add phone` writes `phone.wavex`, the device file your app connects with.
   In production your app can make its own key and register only the public half.
3. **Connect from your app**, in a few lines.

**Android (Kotlin)**, from Maven Central:

```kotlin
implementation("io.github.wavexvpn:wavex-android:1.0.0")      // app/build.gradle.kts
```

```kotlin
val client = Mobile.newClient(deviceFile, "Android 15 · MyApp 1.0", true, vpn, listener)
client.connect(15_000)   // returns once connected
client.disconnect()
```

**Windows (C):**

```c
int64_t h = wavex_create(device_file, "{\"route_all\": true, \"kill_switch\": true}", on_event, NULL);
wavex_connect(h, 30000);   /* returns once connected */
wavex_disconnect(h);
```

## Built with the SDK

[WAVEX Connect](https://github.com/wavexVPN/wavex-connect), the WAVEX client app for Windows (and soon Android), is
built on this SDK.

## Licence and support

The SDK is free to use for building apps that connect to WAVEX gateways. The WAVEX protocol's source is public
(Business Source License 1.1, Apache-2.0 four years after each release): [wavexVPN/wavex](https://github.com/wavexVPN/wavex).
Questions and bugs: [Issues](https://github.com/wavexVPN/wavex-sdk/issues).
Security issues: [WAVEX security policy](https://github.com/wavexVPN/wavex/security/policy).

---

Built by [WAVEINNO](https://waveinno.com).
