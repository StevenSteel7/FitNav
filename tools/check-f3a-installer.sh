#!/usr/bin/env bash
set -euo pipefail
project_dir="$(cd "$(dirname "$0")/.." && pwd)"
cd "$project_dir"
java_home="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
android_sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
android_jar="$android_sdk/platforms/android-36/android.jar"
resource_jar="$project_dir/app/build/intermediates/compile_and_runtime_r_class_jar/debug/processDebugResources/R.jar"
classes="$(mktemp -d)"
trap 'rm -rf "$classes"' EXIT
"$java_home/bin/javac" --release 17 -cp "$android_jar:$resource_jar" -d "$classes" \
  app/src/main/java/dev/fitnav/bridge/F3aInstaller.java tools/F3aInstallerSmokeTest.java
"$java_home/bin/java" -cp "$classes:$android_jar:$resource_jar" dev.fitnav.bridge.F3aInstallerSmokeTest \
  native/build/fitnav.f3a native/build/fitnav.f3x
