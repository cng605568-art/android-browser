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
adb exec-out screencap -p > "$log_dir/start.png"
# A real page, through an http(s) VIEW intent like links from other apps.
adb shell am start -W -a android.intent.action.VIEW -d "https://example.com" "$package"
sleep 20
adb exec-out screencap -p > "$log_dir/page.png"

adb logcat -d -v time > "$log_dir/logcat.txt"
pid="$(adb shell pidof "$package" | tr -d '\r')"

echo "::group::Crash reports"
grep -n -A 60 "FATAL EXCEPTION" "$log_dir/logcat.txt" || echo "No FATAL EXCEPTION in the log."
echo "::endgroup::"
echo "::group::Browser and GeckoView log"
# Every process of the app (main, content, GPU) logs with the package name or a Gecko tag.
pids="$(adb shell ps -A -o PID,NAME | awk -v p="$package" '$2 ~ "^"p {print $1}' | paste -sd'|')"
if [ -n "$pids" ]; then
  grep -E "\( *($pids)\)" "$log_dir/logcat.txt" | grep -vE " [VD]/" | tail -400
else
  grep -E "Gecko|$package" "$log_dir/logcat.txt" | tail -400
fi
echo "::endgroup::"
# Screenshots go into the log as base64 JPEG in short lines, so they survive log truncation.
for shot in start page; do
  image="$log_dir/$shot.png"
  if command -v convert > /dev/null; then
    convert "$image" -quality 60 "$log_dir/$shot.jpg" && image="$log_dir/$shot.jpg"
  fi
  echo "::group::Screenshot $shot ($(basename "$image"), base64)"
  base64 -w 1000 "$image" | sed "s/^/SHOT-$shot /"
  echo "::endgroup::"
done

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
