# Fit Nav

Google Maps navigation on a Samsung Galaxy Fit3: live minimap images, turn directions, distance and a connection indicator, with an Android companion app and a native `.f3a` band app.

Download the APK, the FitNav Link firmware package and the optional standalone band app from [Releases](https://github.com/StevenSteel7/FitNav/releases). The firmware is for **SM-R390 running R390XXU0AZA3 only**.

## Start navigation

1. Install the release APK on the paired Android phone.
2. Grant notification access, app notifications and Nearby devices access in Fit Nav. Touch lock is optional.
3. If needed, install the compatible modified firmware using Fit3 Manager; see [installation](docs/installation.md).
4. Open **Show setup → Fit3 setup → Install/repair Fit Nav on band**, then open **Apps → Fit Nav** on the band. The Android app installs `.f3a` directly and preserves other installed apps.
5. Start a route in Google Maps. When Fit Nav detects navigation, tap **Start navigation** and approve Android screen sharing. Keep the floating Google Maps minimap visible.

Direction updates send automatically when Maps navigation is detected and Bluetooth permission is granted. There is no separate native sender switch. Map images use Android's screen-sharing approval. Settings offer 3- or 5-second map updates and an optional faster rate near turns.

## Band firmware

Firmware downloads use `FitNav-Link-v<version>-R390XXU0AZA3.bin`. See [firmware versions](docs/firmware-versions.md) for the current build and naming scheme.

FitNav Link v0.8.7 replaces the **Calculator** slot with **Apps**, preserves World Clock, and supports Fit3 Manager's `.f3a` apps. **Settings → Advanced features → Triple press Home button** can open the Apps menu or an installed app. The Apps list reads artwork from app metadata, so later app icon updates do not require another firmware flash.

Fit Nav uses alternating files with CRC32 checks for directions and map frames. Its display controls keep the screen awake at 90% brightness and pause adaptive brightness while the app is open, restoring it on exit. A two-second hold opens the app's action menu.

## Build and verify

See [building](docs/building.md), [Android emulator checks](tools/android-compat/README.md), and [release notes](docs/releases/v0.8.7.md). Build the native app before assembling the Android APK. Build outputs and firmware are distributed as release assets rather than committed to source.

The published APK is a development build matching the APK installed on the paired Moto. The latest install-panel regression was verified on Android 12; emulator checks do not prove physical Bluetooth or firmware behavior.

Vendored dependencies retain their upstream notices and licenses. See [THIRD_PARTY.md](THIRD_PARTY.md). This is an unofficial project, unaffiliated with Samsung or Google.
