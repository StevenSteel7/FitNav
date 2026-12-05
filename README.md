# Fit Nav

Google Maps navigation on your Samsung Galaxy Fit3: live minimap images, turn directions, distance, a connection indicator and battery status. Fit Nav is the phone and band app; **FitNav Link** is the modified band firmware.

## Quick setup

> **CAUTION — flash only on a Samsung Galaxy Fit3 SM-R390 running R390XXU0AZA3. Flashing incompatible hardware or firmware can brick your band.** Check the model and firmware version before resetting or flashing. Keep the original stock firmware for recovery, charge the band to at least 50%, and make sure no other OTA update is pending.

1. **Reset your Galaxy Fit3 for first-time setup.** Sync or back up your data first: a factory reset erases the band's data.
2. **Download Fit3 Manager.** Install the community [Fit3 Manager Android APK](https://github.com/Musicalista/fit3-store-apps-games/releases/download/1.0/fit3-manager.apk) and connect it to your band. [Upstream release and credits](https://github.com/Musicalista/fit3-store-apps-games/releases/tag/1.0).
3. **Flash FitNav Link using Fit3 Manager.** [Download FitNav Link v0.8.7](https://github.com/StevenSteel7/FitNav/releases/download/v0.8.7/FitNav-Link-v0.8.7-R390XXU0AZA3.bin). In Fit3 Manager, open **Firmware**, select the `.bin`, wait for verification, then follow its transfer and installation prompts. Keep the phone and band together and do not interrupt the update.
4. **Download and install Fit Nav on your phone.** Install the [Fit Nav Android APK](https://github.com/StevenSteel7/FitNav/releases/download/v0.8.7/FitNav-v0.8.7-debug.apk). In Fit Nav, grant **notification access**, **notifications** and **Nearby devices** access. Touch lock is optional.
5. **Install Fit Nav on the band.** Open **Apps** on the band once. On the phone, open **Fit Nav → Show setup → Fit3 setup → Install/repair Fit Nav on band**. When installation finishes, open **Apps → Fit Nav** on the band.
6. **Start a route in Google Maps.** Fit Nav detects active navigation and shows a **Fit Nav Maps** notification. Tap it and approve Android's screen-sharing prompt. Keep the floating Google Maps minimap visible; the map and directions will be sent to Fit Nav on your band.

For later app updates, a band that already has the compatible Apps loader can use **Install/repair Fit Nav on band** without another factory reset or firmware flash. All downloads and checksums are on the [release page](https://github.com/StevenSteel7/FitNav/releases/tag/v0.8.7).

## Bluetooth security limitation

**FitNav Link is less secure than stock firmware.** Its Bluetooth patch keeps the band's serial file/command service connectable and allows connections **without pairing**. **Any nearby Bluetooth device that knows the band's Bluetooth address may connect**, including devices other than your paired phone.

This is a firmware-wide limitation: it remains active after you close Fit Nav and can expose the band's file/command service to unauthorized connections. Restoring stock firmware restores the stock Bluetooth connection restrictions.

## FitNav Link firmware features

The current firmware is **FitNav Link v0.8.7**. See [firmware versions](docs/firmware-versions.md) for versioned download names and compatibility.

- **Triple-press app shortcuts:** on the band, open **Settings → Advanced features → Triple press Home button**. Select **Apps menu** or an installed app, then press the physical Home/side button three times to launch it.
- **Fit3 Manager app support:** install `.f3a` apps alongside Fit Nav, with app names and icons in the Apps list. App icon updates use metadata supplied by the installer.
- **Apps menu:** Apps occupies the Calculator slot, while World Clock remains available.
- **Navigation display:** view the minimap and directions with a smoothly pulsing connection dot and battery indicator.

## How Fit Nav behaves

While **Fit Nav is open on the band**:

- Brightness is held at **90%**.
- Normal screen timeout and wrist-down screen-off behavior are temporarily disabled, keeping the map visible.
- Adaptive brightness is temporarily paused to prevent automatic dimming and brightness flicker.
- Your previous brightness, screen-off and adaptive-brightness settings are restored when you exit the app.
- Hold the screen for **2 seconds** to open the action menu. **Reset and close** exits Fit Nav.

On the phone, direction updates send automatically after Maps navigation is detected and Bluetooth permission is granted. Sharing map images requires Android's screen-sharing approval each session. Fit Nav settings offer **3- or 5-second** map updates, plus an optional faster rate near turns. Touch lock remains optional.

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

The full matrix passed **91 check groups across seven Android versions on 5 December 2026**, using an earlier development APK. The **released v0.8.7 APK** has a separate passing **Android 12 install-panel regression**; the full seven-version matrix has not been rerun on that exact APK. Later optional-touch-lock checks also passed on Android 12 and 16.

## Tests completed

- **Permissions and onboarding:** first launch, notification-access Settings and listener binding, Nearby devices denial/retry/grant, and Android 13+ notification permission handling.
- **Navigation and screen sharing:** simulated Maps notification parsing, live Start-button readiness, screen-sharing consent cancellation/retry, actual MediaProjection frames, foreground notifications, capture restart and Volume Up to stop.
- **Settings and touch lock:** Save versus Back, Material You colors, accessibility-service binding, and optional touch lock remaining off or being declined without blocking navigation. Capture cleanup also checks that an old transfer worker cannot overwrite a newer session.
- **Band-app installation:** valid `.f3a` files, CRC/format rejection, repeatable repair, preservation of other apps and their icons, duplicate entries and app-list capacity. Android 12 checks cover icon rendering, automatic sending with the old disabled flag, Bluetooth permission enforcement, and the released APK's stable install panel.
- **Native app and firmware:** ARM emulator checks for app icons, all 12 app slots, triple-press selection, app-list reordering, two-second hold/close behavior, display settings restoration and CRC fallback. Firmware validation checks the updater hash, layout and all **73 components**. Source rebuilds reproduced the release band app and firmware byte for byte.
- **Physical phone:** the APK was installed on a Moto Edge 60 Pro, and the installed package's checksum was verified against the released APK. The paired Moto runs Android 17 / API 37.

Maps notification callbacks are simulated in the Android suite; it does not validate real Google Maps GPS/PiP content or physical Fit3 Bluetooth transfers. The exact latest firmware image has passed package and ARM emulator checks but has not been physically flashed and verified during release preparation. See the [recorded test results](tests/reports/2026-12-05.json) for APK hashes and check details.

## Build and verify

See [building](docs/building.md), [Android emulator checks](tools/android-compat/README.md), and [release notes](docs/releases/v0.8.7.md). Build the native app before assembling the Android APK. Build outputs and firmware are distributed as release assets rather than committed to source.

The published APK is a development build matching the APK installed on the paired Moto. The latest install-panel regression was verified on Android 12; emulator checks do not prove physical Bluetooth or firmware behavior.

Vendored dependencies retain their upstream notices and licenses. See [THIRD_PARTY.md](THIRD_PARTY.md). This is an unofficial project, unaffiliated with Samsung or Google.
