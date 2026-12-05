# Compatibility and testing

[Back to setup](../README.md#quick-setup)

## Band hardware and firmware

> **CAUTION — flash only on a Samsung Galaxy Fit3 SM-R390 running R390XXU0AZA3. Flashing incompatible hardware or firmware can brick your band.** Check the model and firmware version before resetting or flashing. Keep the original stock firmware for recovery, charge the band to at least 50%, and make sure no other OTA update is pending.

FitNav Link v0.8.7 targets **Samsung Galaxy Fit3 SM-R390 / R390XXU0AZA3**. Other watch models and firmware versions are unsupported.

## Android compatibility

The APK declares **Android 8.0 (API 26)** as its minimum version. Android 8.0–11 have **not been validated**; the completed emulator matrix covers Android 12–17.

| Android version | API | Development emulator matrix |
|---|---:|---|
| 8.0–11 | 26–30 | Not tested |
| 12 | 31 | PASS — 13 check groups |
| 12L | 32 | PASS — 13 check groups |
| 13 | 33 | PASS — 13 check groups |
| 14 | 34 | PASS — 13 check groups |
| 15 | 35 | PASS — 13 check groups |
| 16 | 36 | PASS — 13 check groups |
| 17 | 37 | PASS — 13 check groups |

The full matrix passed **91 check groups across seven Android versions on 5 December 2026**, using an earlier development APK. The **released v0.8.7 APK** is a development build and has a separate passing **Android 12 install-panel regression**; the full seven-version matrix has not been rerun on that exact APK. Later optional-touch-lock checks also passed on Android 12 and 16.

## Tests completed

- **Permissions and onboarding:** first launch, notification-access Settings and listener binding, Nearby devices denial/retry/grant, and Android 13+ notification permission handling.
- **Navigation and screen sharing:** simulated Maps notification parsing, live Start-button readiness, screen-sharing consent cancellation/retry, actual MediaProjection frames, foreground notifications, capture restart and Volume Up to stop.
- **Settings and touch lock:** Save versus Back, Material You colors, accessibility-service binding, and optional touch lock remaining off or being declined without blocking navigation. Capture cleanup also checks that an old transfer worker cannot overwrite a newer session.
- **Band-app installation:** valid `.f3a` files, CRC/format rejection, repeatable repair, preservation of other apps and their icons, duplicate entries and app-list capacity. Android 12 checks cover icon rendering, automatic sending with the old disabled flag, Bluetooth permission enforcement, and the released APK's stable install panel.
- **Native app and firmware:** ARM emulator checks for app icons, all 12 app slots, triple-press selection, app-list reordering, two-second hold/close behavior, display settings restoration and CRC fallback. Firmware validation checks the updater hash, layout and all **73 components**. Source rebuilds reproduced the release band app and firmware byte for byte.
- **Physical phone:** the APK was installed on a Moto Edge 60 Pro, and the installed package's checksum was verified against the released APK. The paired Moto runs Android 17 / API 37.

Maps notification callbacks are simulated in the Android suite; it does not validate real Google Maps GPS/PiP content or physical Fit3 Bluetooth transfers. The exact latest firmware image has passed package and ARM emulator checks but has not been physically flashed and verified during release preparation. See the [recorded test results](../tests/reports/2026-12-05.json) for APK hashes and check details.

