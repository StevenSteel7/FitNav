# Building Fit Nav

Required: JDK 21, Android SDK platform 36/build-tools 36.0.0, Python 3, and the Arm GNU embedded toolchain (`arm-none-eabi-gcc`, `ld`, `objcopy`, `nm`, `size`, `objdump`). The vendored SDKs include the local firmware changes; no submodule initialization is needed.

```sh
python3 -m venv .venv-native
.venv-native/bin/python -m pip install -r requirements-native.txt
./tools/build-native.sh
./gradlew :app:assembleDebug
```

Set `ANDROID_HOME` and `JAVA_HOME`, or configure the SDK through Android Studio. The APK is `app/build/outputs/apk/debug/app-debug.apk`. Android bundles only `native/build/fitnav.f3a`; the legacy `.f3x` output remains available to PC tools. Debug builds use your local Android debug key; signing keys are not included here.

## Firmware

Supply your own original **R390XXU0AZA3** package at `local/firmware/stock/stock-aza3.bin`:

```sh
mkdir -p local/firmware/fitnav-link/v0.8.7
.venv-native/bin/python -I third_party/fit3-toolkit/src/build_firmware.py \
  local/firmware/stock/stock-aza3.bin \
  local/firmware/fitnav-link/v0.8.7/FitNav-Link-v0.8.7-R390XXU0AZA3.bin \
  --f3a --slot Calculator --label Apps --languages all --triple-fitnav
.venv-native/bin/python -I third_party/fit3-toolkit/src/firmware/validate_fwd.py \
  local/firmware/fitnav-link/v0.8.7/FitNav-Link-v0.8.7-R390XXU0AZA3.bin
```

The loader's legacy font generator selects an available system font, so firmware generated on another OS may not be byte-identical to the release. Use the published SHA256SUMS to check downloaded assets.

## Checks

```sh
./tools/check-parser.sh
./tools/check-f3a-installer.sh
.venv-native/bin/python tools/check-f3a-icons.py
.venv-native/bin/python tools/check-f3a-close.py
```

Firmware emulator checks need the matching firmware output (or release package copied to the same path). Icon and installer UI checks require the project-owned Android 12 AVD described in `tools/android-compat/README.md`. Run the focused UI regression with `tools/check-installer-ui.py`. It starts only emulator-5580 and does not operate the paired phone.
