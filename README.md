# Fit Nav

Google Maps navigation on your Samsung Galaxy Fit3: live minimap images, turn directions, distance, a connection indicator and battery status. Fit Nav is the phone and band app; **FitNav Link** is the modified band firmware.

## Quick setup

Check [compatibility and testing](docs/compatibility.md) before resetting or flashing your band.

1. **Reset the band for first-time setup.** Back up your data first; resetting erases it.
2. **Install [Fit3 Manager](https://github.com/Musicalista/fit3-store-apps-games/releases/download/1.0/fit3-manager.apk)** on your phone and connect to the band.
3. **Install [FitNav Link firmware](https://github.com/StevenSteel7/FitNav/releases/download/v0.8.7/FitNav-Link-v0.8.7-R390XXU0AZA3.bin)** using Fit3 Manager's **Firmware** screen. Follow its verification and installation prompts, and keep both devices together until it finishes.
4. **Install [Fit Nav](https://github.com/StevenSteel7/FitNav/releases/download/v0.8.7/FitNav-v0.8.7-debug.apk)** on your phone. Allow notification access, notifications and Nearby devices access.
5. **Install Fit Nav on the band.** Open **Apps** on the band once. On the phone, go to **Fit Nav → Show setup → Fit3 setup → Install/repair Fit Nav on band**. Then open **Apps → Fit Nav** on the band.
6. **Start a route in Google Maps.** Tap the **Fit Nav Maps** notification, approve screen sharing, and keep the floating Maps window visible.

For later app updates, a band that already has the compatible Apps loader can use **Install/repair Fit Nav on band** without another factory reset or firmware flash. All downloads and checksums are on the [release page](https://github.com/StevenSteel7/FitNav/releases/tag/v0.8.7).

## Restore stock firmware

Want to go back to Samsung's original firmware?

1. Download [stock AZA3 firmware — `stock-aza3.bin`](https://raw.githubusercontent.com/yuriyurin/fit3-flasher/588454f473254aac814fe53ee79709d8516c9e33/firmware/stock-aza3.bin) from the upstream fit3-flasher project.
2. In **Fit3 Manager → Firmware**, select `stock-aza3.bin` and follow the verification, transfer and installation prompts. Keep the phone and band together until the update finishes.

This restores the stock interface and Bluetooth connection restrictions. A factory reset alone does not restore stock firmware. The same [compatibility requirements](docs/compatibility.md) apply.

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

Vendored dependencies retain their upstream notices and licenses. See [THIRD_PARTY.md](THIRD_PARTY.md). This is an unofficial project, unaffiliated with Samsung or Google.

## Support

If Fit Nav is useful to you, consider [buying me a coffee](https://buymeacoffee.com/StevenSteel7) to support its development.
