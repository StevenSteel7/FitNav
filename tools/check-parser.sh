#!/usr/bin/env bash
set -euo pipefail

java_home="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
if [[ ! -x "$java_home/bin/javac" ]]; then
  echo "Set JAVA_HOME to a JDK 17 installation" >&2
  exit 1
fi

classes="$(mktemp -d)"
trap 'rm -rf "$classes"' EXIT

"$java_home/bin/javac" -d "$classes" \
  app/src/main/java/dev/fitnav/bridge/NavigationTextParser.java \
  app/src/main/java/dev/fitnav/bridge/MapUpdateRate.java \
  app/src/main/java/dev/fitnav/bridge/NativeNavRecord.java \
  app/src/main/java/dev/fitnav/bridge/NavigationReadiness.java \
  app/src/main/java/dev/fitnav/bridge/MapsNavigationState.java \
  tools/NavigationTextParserSmokeTest.java \
  tools/NativeNavRecordSmokeTest.java \
  tools/NavigationReadinessSmokeTest.java
"$java_home/bin/java" -cp "$classes" dev.fitnav.bridge.NavigationTextParserSmokeTest
"$java_home/bin/java" -cp "$classes" dev.fitnav.bridge.NativeNavRecordSmokeTest
"$java_home/bin/java" -cp "$classes" dev.fitnav.bridge.NavigationReadinessSmokeTest

