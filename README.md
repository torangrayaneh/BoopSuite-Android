# BoopSuite Android

An Android-native Wi-Fi environment viewer inspired by the discovery and reporting portions of the original Linux/Python BoopSuite project.

## Implemented in this Android build
- Nearby Wi-Fi scan results exposed by Android's public Wi-Fi API.
- SSID, BSSID, advertised security capabilities, frequency, estimated channel, band and RSSI.
- Signal strength indicator and signal-level sorting.
- Search by SSID, BSSID or security mode.
- Filter by 2.4, 5 and 6 GHz bands.
- Detail sheet with copy-to-clipboard.
- Local CSV report export through Android's document picker.
- Basic visible-configuration warnings for open/unknown and legacy WEP/WPA networks.
- Dark UI and Persian labels.

## Platform and feature limits
This is not a one-to-one port of the original Linux application. Android's public Wi-Fi scan APIs do **not** expose arbitrary 802.11 monitor-mode frames, packet injection, EAPOL capture, or low-level channel hopping. These capabilities are therefore not falsely presented as implemented.

Some Android devices/versions throttle scans or require location services and runtime permissions. A displayed open/unknown label is based on the scan result's advertised capabilities and is not a complete security audit. A clean warning does not prove a network is secure.

Use only on networks and equipment you own or are explicitly authorized to assess.

## Build
GitHub Actions workflow **Android APK** builds a debug APK on every push to `main` and uploads it as an artifact named `BoopSuite-debug-apk`. The debug APK is suitable for testing; it is not a Play Store release signing configuration.
