#!/usr/bin/env bash
set -euo pipefail

if ! command -v adb >/dev/null 2>&1; then
  echo "adb is not installed or is not on PATH" >&2
  exit 1
fi

if [[ "$(adb get-state 2>/dev/null || true)" != "device" ]]; then
  echo "No authorized Android phone found. Connect USB, enable USB debugging, and accept the phone prompt." >&2
  exit 1
fi

stamp="$(date +%Y%m%d-%H%M%S)"
output="captures/phone-${stamp}"
mkdir -p "$output"

adb devices -l > "$output/adb-devices.txt"
adb shell getprop ro.product.manufacturer | tr -d '\r' > "$output/manufacturer.txt"
adb shell getprop ro.product.model | tr -d '\r' > "$output/model.txt"
adb shell getprop ro.build.version.release | tr -d '\r' > "$output/android-version.txt"
adb shell pm list packages | tr -d '\r' | grep -E 'samsung.*(watchmanager|wearable|fit3)|com\.google\.android\.apps\.maps' \
  > "$output/relevant-packages.txt" || true

packages=(
  com.samsung.android.app.watchmanager
  com.samsung.wearable.fit3plugin
)

for package in "${packages[@]}"; do
  package_dir="$output/$package"
  paths="$(adb shell pm path "$package" 2>/dev/null | tr -d '\r' || true)"
  if [[ -z "$paths" ]]; then
    echo "$package is not installed" | tee "$package_dir-not-installed.txt"
    continue
  fi

  mkdir -p "$package_dir"
  adb shell dumpsys package "$package" > "$package_dir/package-metadata.txt"
  while IFS= read -r entry; do
    remote="${entry#package:}"
    [[ -z "$remote" ]] && continue
    adb pull "$remote" "$package_dir/$(basename "$remote")"
  done <<< "$paths"
done

echo "Captured installed Samsung artifacts in $output"

