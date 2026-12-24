# BoopSuite Android

An Android-native Wi-Fi visibility and diagnostics app inspired by the observable network-inventory features of the original BoopSuite project.

## Current implementation
- Lists nearby Wi-Fi scan results exposed by Android.
- Shows SSID, BSSID, advertised security capabilities, frequency, and signal strength.
- Requests the runtime permissions required for Wi-Fi scan results.
- Builds a debug APK through GitHub Actions.

## Important platform limitations
The original project targets Linux and relies on Python, desktop Tkinter, Scapy/Pyric, privileged packet capture, and wireless monitor-mode support. Those capabilities cannot be transparently carried over to a standard Android app. Android's public Wi-Fi APIs expose a more limited set of scan results, and scan frequency is throttled by the operating system and device firmware.

This Android port does not capture authentication handshakes, inject packets, recover Wi-Fi passwords, or stop system networking services. Advanced diagnostics will be added only where Android APIs and the device hardware support them safely and legitimately.

## Build
Open this repository in Android Studio or run:

```bash
gradle assembleDebug
```

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. A successful GitHub Actions run also publishes it as the `BoopSuite-debug-apk` artifact.
