#!/usr/bin/env bash
# Installs the APK on the running emulator, opens the browser, loads a page, and fails if the
# app crashed or stopped. Prints the crash stack trace and the browser's log either way.
set -uo pipefail

apk="$1"
package="io.github.cng605568art.browser"
log_dir="${RUNNER_TEMP:-/tmp}/smoke"
mkdir -p "$log_dir"

adb install -r -g "$apk"
adb logcat -c

adb shell am start -W -n "$package/.MainActivity"
sleep 20
# A real page, through an http(s) VIEW intent like links from other apps.
adb shell am start -W -a android.intent.action.VIEW -d "https://example.com" "$package"
sleep 20

adb logcat -d -v time > "$log_dir/logcat.txt"
adb exec-out screencap -p > "$log_dir/screen.png"
pid="$(adb shell pidof "$package" | tr -d '\r')"

echo "::group::Crash reports"
grep -n -A 60 "FATAL EXCEPTION" "$log_dir/logcat.txt" || echo "No FATAL EXCEPTION in the log."
echo "::endgroup::"
echo "::group::Browser and GeckoView log"
grep -E "AndroidRuntime|$package|GeckoView|GeckoRuntime|Gecko |WebExtension|E/" "$log_dir/logcat.txt" | tail -300
echo "::endgroup::"

if grep -q "FATAL EXCEPTION" "$log_dir/logcat.txt"; then
  echo "::error::The browser crashed. See 'Crash reports' above."
  grep -m1 -A 25 "FATAL EXCEPTION" "$log_dir/logcat.txt"
  exit 1
fi
if [ -z "$pid" ]; then
  echo "::error::The browser is no longer running after launch."
  exit 1
fi
echo "The browser is running (pid $pid) after opening and loading a page."
