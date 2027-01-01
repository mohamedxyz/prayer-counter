#!/usr/bin/env bash
# Installs the test build on a running emulator, runs the on-device tests while moving the
# proximity sensor, then presses buttons at random and fails on any crash.
set -euo pipefail
pkg=io.github.mohamedxyz.prayercounter.dev
mkdir -p emulator-report

adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c

# Each pass is one sajda: covered for two seconds, clear for two.
( while true; do
    adb emu sensor set proximity 0 >/dev/null; sleep 2
    adb emu sensor set proximity 1 >/dev/null; sleep 2
  done ) &
mover=$!
trap 'kill $mover 2>/dev/null || true' EXIT
adb shell am instrument -w "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee emulator-report/tests.txt
kill $mover
grep -q '^OK (' emulator-report/tests.txt

adb shell am start -W -n "$pkg/io.github.mohamedxyz.prayercounter.MainActivity"
sleep 3
adb exec-out screencap -p > emulator-report/home.png
# A fixed seed, so a failure can be repeated.
adb shell monkey -p "$pkg" -s 7 --throttle 60 --pct-syskeys 0 --pct-appswitch 0 800 > emulator-report/monkey.txt 2>&1 \
  || { tail -40 emulator-report/monkey.txt; exit 1; }
adb logcat -d -b crash > emulator-report/crash.txt
if grep -q "$pkg" emulator-report/crash.txt; then cat emulator-report/crash.txt; exit 1; fi
echo "No crashes."
