# Fit Nav Android compatibility checks

This instrumentation suite tests Android 12 through Android 17, including 12L, on isolated ARM64 emulators. It does not pre-grant Fit Nav's permissions with ADB.

The checks cover:

- First-launch explanation, notification-access Settings, and actual listener binding.
- Nearby devices permission denial, retry, and grant.
- Notification permission denial/retry on Android 13+, and the absence of that runtime prompt on Android 12/12L.
- Google Maps callback parsing and the Start button's live readiness state.
- Touch lock defaults off; declining its access and turning it off leave navigation available.
- Optional touch-lock access, cancellation, retry, and actual accessibility-service binding.
- Settings Save versus Back.
- Screen-sharing consent cancellation and approval, actual MediaProjection frames, and foreground notifications.
- First-use Android fullscreen guidance, dismissed using a normal injected touch.
- Capture without a touch-lock overlay, then opting in and attaching the overlay on restart; Volume Up stops both modes.
- A deterministic regression for a retired transfer worker completing after a newer session starts.
- Material You palette loading.

Maps notification callbacks are simulated inside the test APK; Google-signed Maps is preserved. Actual Google Maps GPS/PiP pixels and physical Fit3 Bluetooth transfers are not emulated.

## Run

Build `:app:assembleDebug` first. The runner expects SDK build-tools 36.0.0, platform android-36, the default Android debug signing key, and AVDs named `FitNav_Compat_API31` through `FitNav_Compat_API37`.

Each test AVD should use its corresponding Google APIs/Play Store ARM64 system image, a phone display, and a separate userdata directory. These project-owned profiles use 720×1600 at 280 dpi. The runner starts them read-only, one at a time, with snapshots disabled. It never operates on the connected Moto.

The default renderer is `host` (verified on Apple M4). Use `--gpu swiftshader` if host graphics is unavailable. Keep other heavy builds idle while running the matrix; overloaded first-boot system services can cause permission-screen focus timeouts.

```sh
JAVA_HOME=/path/to/jdk21 \
python3 tools/android-compat/run.py \
  --apis 31,32,33,34,35,36,37 \
  --output local/validation/android-compat
```

Use `--continue` to preserve existing version results when repeating selected API levels. Reports include the tested APK hash, an archived `FitNav-debug.apk`, per-version instrumentation output, runtime-error logs, and screenshots. A failed or interrupted run remains marked as failed until it is repeated successfully.

Retained results must match the current APK hash. After changing app code and rebuilding, rerun all API levels or select a new output folder.
