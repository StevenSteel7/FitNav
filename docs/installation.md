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
