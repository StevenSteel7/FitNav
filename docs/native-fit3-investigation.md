> Historical investigation note. Follow README.md and docs/installation.md for the current build and setup.

# Native Galaxy Fit3 app investigation

Date: 2026-11-24

## Conclusion

The FitBoy post is showing native code running on the band, not a normal Android notification companion. The author has not published the source or installation method, so the exact implementation is unknown. The most likely route is the public Galaxy Fit3 firmware-patching work described below, possibly using a small C Game Boy core such as the SquintBoy port mentioned by another Fit3 owner.

The user's band reports exactly `R390XXU0AZA3`, the one firmware supported by the public `fit3-toolkit` app ABI. The toolkit was pinned locally at commit `c9ecea8a3278553c3e768d648dc090fc4725de4f`.

## FitNav implementation prepared locally

- `native/fitnav.c` is an installable Application Hub app. It uses the firmware's LVGL 8.3 functions and polls `/user/fitnav0.dat` and `/user/fitnav1.dat` once per second.
- Each file is a fixed 128-byte little-endian record: magic, version, sequence, flags, distance, two instruction lines, ETA/status, reserved bytes, and CRC32 over the first 124 bytes.
- Alternating slots make updates failure-tolerant: a partial new file fails CRC while the older complete slot remains valid.
- The Android app implements the observed SPP write sequence (`300`, `33bin`, data plus little-endian CRC32, `32`, `34`) to those two fixed paths only. It coalesces duplicate notifications and permits at most one attempt every three seconds.
- Native sending is disabled by default and guarded by an explicit warning. The normal notification bridge continues to work without patched firmware.
- `native/build/fitnav.f3x` was built and validated locally: 3,531 bytes total, 1,336-byte Thumb-2 image, 19 relocations, app descriptor at image offset `0x524`.

No firmware package was created, uploaded, or installed, and nothing was written to the band during this implementation.

## What is observed

- The Reddit author reports saving, 30–55 FPS, and transferring user-supplied `.gb` files from an Android "FitBoy Transfer" app. Source is promised later but is not public at the time of this note.
- The user's installed Fit3 plugin is version `2.2.14.26092941N` (`versionCode 126092941`). Its APK SHA-256 is `99038c71d3852912fcc20419f90a63eca00a96d783f54371243c07e6a1b0165a`.
- Decompiled plugin code declares SPP UUID `db764ac8-4b08-7f25-aafe-59d03c27bae3` and uses a `33<extension>,<filename>,<length>` file announcement followed by the `00AT^OTA_UPDATE` command. Those are the same protocol family documented by the community toolchain.
- The phone currently reports a paired `paired Galaxy Fit3` advertising that SPP UUID.
- The decompiled Samsung plugin contains Google Maps in a `DEFAULT` exclusion list. The exact effect of that list still needs call-site/runtime confirmation, but it supports using our own FitNav notification as the compatibility layer rather than relying on Maps being forwarded directly.

## Likely native-app chain

1. Start with the user's own stock `R390XXU0AZA3` firmware package.
2. Patch a free region in the Cortex-M4F/FreeRTOS firmware with an application hub/loader and replace one stock app-list entry (the public toolkit uses World Clock).
3. Flash the rebuilt, checksum-repaired firmware through the Fit3's Bluetooth SPP file service and trigger the stock OTA installer.
4. Compile the emulator as Thumb-2 native code against firmware function addresses and LVGL UI functions. A larger emulator may be built into the firmware; smaller apps can use the community `.f3x` loader.
5. Transfer ROM and save files under `/user/` using the same SPP file protocol from an Android companion app.

The public `.f3x` format caps a dynamically installed native image at 32 KiB and is tied to exact firmware addresses. That makes a built-in emulator or a custom loader more likely than an unmodified `.f3x` package, but this remains an inference until FitBoy's source is published.

## Safety boundary

The firmware match is confirmed, but that removes only the version mismatch risk. A failed flash can still boot-loop or brick the band. The first modified flash may require a factory reset. The default community SPP patch also makes the service reachable without pairing by anyone nearby who knows the Bluetooth address; this is required by the current live file-transfer design and is a material security tradeoff.

Do not flash without a verified stock recovery package, at least 50% charge, a complete package validation, read-back verification, and explicit user approval immediately before the irreversible OTA-start command.

## Sources

- [FitBoy Reddit post](https://www.reddit.com/r/GalaxyFit/comments/1y34n0g/fitboy_gameboy_emulator_for_the_galaxy_fit3/)
- [fit3-toolkit](https://github.com/yksen/fit3-toolkit)
- [Firmware architecture notes](https://raw.githubusercontent.com/yksen/fit3-toolkit/master/docs/details.md)
- [Bluetooth file protocol](https://raw.githubusercontent.com/yksen/fit3-toolkit/master/docs/protocol.md)
- [Installable `.f3x` format](https://raw.githubusercontent.com/yksen/fit3-toolkit/master/docs/f3x.md)
- [Verified-vs-open status](https://raw.githubusercontent.com/yksen/fit3-toolkit/master/docs/status.md)
- [Alternative firmware/app-store work](https://github.com/Musicalista/freemyfit3)

