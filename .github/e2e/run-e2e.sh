#!/usr/bin/env bash
# Roda os testes instrumentados no emulador e guarda relatório, screenshots e dumps.
# É chamado pelo android-emulator-runner com o emulador já ligado.

set -u

./gradlew :app-thunderbird:connectedFullDebugAndroidTest
status=$?

mkdir -p e2e-artifacts
adb exec-out screencap -p > e2e-artifacts/screen.png || true
adb shell uiautomator dump /sdcard/window.xml > /dev/null 2>&1 || true
adb pull /sdcard/window.xml e2e-artifacts/window.xml > /dev/null 2>&1 || true
adb shell run-as net.thunderbird.android.debug cat files/e2e/after-send.xml \
  > e2e-artifacts/after-send.xml 2> /dev/null || true
adb logcat -d > e2e-artifacts/logcat.txt || true

exit "$status"
