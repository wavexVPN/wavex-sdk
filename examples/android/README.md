# WAVEX SDK example for Android

One screen: paste a device file, press **Connect**, and watch the connection live: download and upload (totals and speed), time connected, gateway, tunnel addresses, DNS and key renewals. It's the whole integration in two Kotlin files, with no libraries
besides the SDK:
- [`WavexVpnService.kt`](app/src/main/java/org/wavex/example/WavexVpnService.kt): the VPN service, which connects
  with the SDK, builds the VPN interface, keeps a notification while connected, and reconnects as an always-on VPN.
- [`MainActivity.kt`](app/src/main/java/org/wavex/example/MainActivity.kt): the screen, and Android's one-time
  permission prompt for the VPN.

## Run it

1. Put `wavex.aar` from the [release](https://github.com/wavexVPN/wavex-sdk/releases/tag/v0.2.0) in `app/libs/`.
2. Open this folder in Android Studio and press **Run**. From a terminal: `./gradlew installDebug`.
3. On your gateway, `sudo wavex-gateway add phone`. Paste the contents of `phone.wavex` into the app and press
   **Connect**.

To check it from your computer, `adb shell curl -s https://api.ipify.org` should print your gateway's IP.

The full guide is in [docs/android.md](../../docs/android.md).
