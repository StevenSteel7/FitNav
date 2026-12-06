# Install the release

## Android phone

Download and install `FitNav-v0.8.7-debug.apk`. This is the development-signed APK verified on the paired Moto. Updating this installed build preserves its data. Grant notification access, notifications and Nearby devices access in Fit Nav. Screen sharing requires Android's consent each session.

## FitNav Link firmware through Fit3 Manager

The `.bin` release asset is a complete package accepted by Fit3 Manager's firmware flow. It is **only for Samsung Galaxy Fit3 SM-R390 with R390XXU0AZA3**.

1. Check the exact band model and current firmware, charge to at least 50%, and keep the original stock package available for recovery. Do not start while another OTA update is pending.
2. Connect using your existing Fit3 Manager setup, open its firmware/flashing screen, and select `FitNav-Link-v0.8.7-R390XXU0AZA3.bin`.
3. Let the Manager validate the package and review its confirmations before starting the update. Keep the phone and band together until the update completes.
4. Open **Apps** on the band once. In Fit Nav on the phone, use **Show setup → Fit3 setup → Install/repair Fit Nav on band**.

The loader occupies the Calculator slot; World Clock remains available. The `.bin` is firmware and is not imported through the Manager's app installer. The optional `fitnav.f3a` is imported through its app installer instead. The Fit Nav Android installer also publishes the matching icon metadata.

If the band already has the compatible Apps loader, ordinary Fit Nav app/icon updates use **Install/repair** and do not require reflashing firmware.

The community Bluetooth file-service patch relaxes stock connection restrictions. Native band apps are not sandboxed. Retain the stock recovery package and use only the matching model/version. Latest firmware checks cover package integrity and ARM emulator behavior; the exact latest image has not been flashed and physically verified during this release preparation.

## Restore stock firmware

Use this to return a supported **SM-R390 / AZA3** band from FitNav Link to Samsung's original AZA3 firmware. This is not a supported downgrade method for bands running other firmware versions.

1. [Download `stock-aza3.bin`](https://raw.githubusercontent.com/yuriyurin/fit3-flasher/588454f473254aac814fe53ee79709d8516c9e33/firmware/stock-aza3.bin) from [yuriyurin/fit3-flasher](https://github.com/yuriyurin/fit3-flasher/blob/588454f473254aac814fe53ee79709d8516c9e33/firmware/stock-aza3.bin). Keep the band at 50% battery or more and make sure no other OTA update is pending.
2. Stop Fit Nav screen sharing and connect the band in Fit3 Manager. Open **Firmware**, select `stock-aza3.bin`, wait for the package checks, and follow the transfer and installation prompts.
3. Keep both devices together and wait for the band to finish updating and reboot. Reconnect through Galaxy Wearable if needed.

Restoring this package removes the FitNav Link firmware patches, including the custom Apps loader, triple-press shortcuts and relaxed Bluetooth connection restrictions. A factory reset by itself only resets data/settings; it does not replace modified firmware. Do not assume this can recover a band that no longer boots or connects.

The linked package's SHA-256 is:

```text
25e692badec82afe111c517c19c5dbdb1d28c8558c2b027143c43f5c8d05998a
```

The download is pinned to an upstream repository revision. Its Git blob matches our local stock package, which passes the updater hash, CRC, layout and all 73 component checks.
