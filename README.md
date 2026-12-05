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

## Build and verify

See [building](docs/building.md), [Android emulator checks](tools/android-compat/README.md), and [release notes](docs/releases/v0.8.7.md). Build the native app before assembling the Android APK. Build outputs and firmware are distributed as release assets rather than committed to source.

The published APK is a development build matching the APK installed on the paired Moto. The latest install-panel regression was verified on Android 12; emulator checks do not prove physical Bluetooth or firmware behavior.

Vendored dependencies retain their upstream notices and licenses. See [THIRD_PARTY.md](THIRD_PARTY.md). This is an unofficial project, unaffiliated with Samsung or Google.
