#!/usr/bin/env bash
# Installs the APK on the running emulator and walks through the browser: start, an article,
# reader view, find in page, history, saving a password (and checking it's stored encrypted),
# a site notification, the Passwords screen and a private tab. Fails if the app crashes or a
# check fails. Prints crash stack traces, the browser's own log and a screenshot of each step
# (base64 JPEG lines in the log).
set -uo pipefail

apk="$1"
package="io.github.cng605568art.browser"
log_dir="${RUNNER_TEMP:-/tmp}/smoke"
mkdir -p "$log_dir"
shots=()
failures=0

# Test pages are served from the CI machine and forwarded to the emulator's own localhost,
# which browsers treat as a secure context (needed for notification permission requests).
python3 -m http.server 8765 --bind 127.0.0.1 --directory .github/smoke-site > "$log_dir/http.log" 2>&1 &
server_pid=$!
trap 'kill "$server_pid" 2> /dev/null' EXIT
adb reverse tcp:8765 tcp:8765
site="http://localhost:8765"

shot() {
  adb exec-out screencap -p > "$log_dir/$1.png"
  shots+=("$1")
}

keys() {
  adb shell input keycombination "$@"
}

open_url() {
  adb shell am start -W -a android.intent.action.VIEW -d "$1" "$package" > /dev/null
}

pass() {
  echo "PASS: $1"
}

fail() {
  echo "::error::$1"
  failures=$((failures + 1))
}

# Prints the centre of the on-screen element whose attribute ($1: text or content-desc) is $2.
find_node() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$log_dir/ui.xml" > /dev/null 2>&1
  python3 - "$log_dir/ui.xml" "$1" "$2" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET

path, attribute, value = sys.argv[1:4]
try:
    nodes = list(ET.parse(path).iter("node"))
except (ET.ParseError, FileNotFoundError):
    nodes = []
for node in nodes:
    if node.get(attribute) == value:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds", "")))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
}

# Slow CI emulators sometimes report their own apps (the launcher) as not responding; that
# dialog would cover the browser. Answer "Wait" so the walkthrough can go on.
dismiss_system_dialogs() {
  local point x y
  point="$(find_node text "Wait")"
  if [ -n "$point" ]; then
    echo "Dismissing an emulator 'not responding' dialog"
    read -r x y <<< "$point"
    adb shell input tap "$x" "$y"
    sleep 2
  fi
}

# Taps the on-screen element whose attribute ($1: text or content-desc) is $2.
tap_node() {
  local point x y
  dismiss_system_dialogs
  point="$(find_node "$1" "$2")"
  if [ -z "$point" ]; then
    echo "No element with $1=\"$2\" on screen"
    return 1
  fi
  read -r x y <<< "$point"
  adb shell input tap "$x" "$y"
}

adb install -r -g "$apk"
# System "app isn't responding" dialogs (from the emulator's own apps) would block the screen.
adb shell settings put global hide_error_dialogs 1
adb logcat -c

adb shell am start -W -n "$package/.MainActivity"
sleep 20
shot start

# An article, opened like a link from another app.
adb shell am start -W -a android.intent.action.VIEW -d "https://en.wikipedia.org/wiki/Common_kestrel" "$package"
sleep 25
shot article

# Ctrl+Alt+R: reader view.
keys KEYCODE_CTRL_LEFT KEYCODE_ALT_LEFT KEYCODE_R
sleep 10
shot reader

# Back to the article, then Ctrl+F and a search.
adb shell input keyevent KEYCODE_BACK
sleep 6
keys KEYCODE_CTRL_LEFT KEYCODE_F
sleep 2
adb shell input text "falcon"
sleep 4
shot find
adb shell input keyevent KEYCODE_ESCAPE
sleep 1

# Ctrl+H: history.
keys KEYCODE_CTRL_LEFT KEYCODE_H
sleep 4
shot history
adb shell input keyevent KEYCODE_BACK
sleep 2

# Sign in on a test page and save the password.
open_url "$site/login.html"
sleep 8
dismiss_system_dialogs
adb shell input tap 540 300
sleep 2
# Pauses let the page take each input before the next key arrives.
adb shell input text "kestrel_user"
sleep 2
adb shell input keyevent KEYCODE_TAB
sleep 2
adb shell input text "kestrel_secret_42"
sleep 2
adb shell input keyevent KEYCODE_ENTER
sleep 5
shot save-password
if tap_node text "Save"; then
  sleep 3
  magic="$(adb shell run-as "$package" head -c 4 files/logins.enc 2> /dev/null | tr -d '\r')"
  stored="$(adb shell run-as "$package" cat files/logins.enc 2> /dev/null | base64 -w 0)"
  if [ "$magic" != "KLG1" ]; then
    fail "Saved passwords file missing or not in the encrypted format (header: '$magic')"
  elif printf '%s' "$stored" | base64 -d | grep -qa -e "kestrel_secret_42" -e "kestrel_user"; then
    fail "The saved passwords file contains plain text"
  else
    pass "password saved, file is encrypted"
  fi
else
  fail "The 'Save password' prompt did not appear after signing in"
fi

# A site asks to send notifications, is allowed, and shows one.
open_url "$site/notify.html"
sleep 6
dismiss_system_dialogs
adb shell input tap 540 1100
sleep 3
shot notification-prompt
if tap_node text "Allow"; then
  sleep 4
  if adb shell dumpsys notification --noredact | grep -q "Kestrel test notification"; then
    pass "site notification shown by Android"
  else
    fail "The site's notification was not posted"
  fi
  adb shell cmd statusbar expand-notifications
  sleep 2
  shot notification
  adb shell cmd statusbar collapse
  sleep 1
else
  fail "The notification permission prompt did not appear"
fi

# Menu > Settings > Saved passwords (the emulator has no screen lock, so it opens with a warning).
tap_node content-desc "Menu"
sleep 2
tap_node text "Settings"
sleep 2
for _ in 1 2 3; do
  if tap_node text "Saved passwords"; then
    break
  fi
  adb shell input swipe 540 1800 540 700 300
  sleep 1
done
sleep 3
shot passwords
# Back to Settings, then back to the page.
adb shell input keyevent KEYCODE_BACK
sleep 1
shot settings-after-back
adb shell input keyevent KEYCODE_BACK
sleep 1

# Ctrl+Shift+P: a private tab.
keys KEYCODE_CTRL_LEFT KEYCODE_SHIFT_LEFT KEYCODE_P
sleep 6
shot private

adb logcat -d -v time > "$log_dir/logcat.txt"
pid="$(adb shell pidof "$package" | tr -d '\r')"

echo "::group::Crash reports"
grep -n -A 60 "FATAL EXCEPTION" "$log_dir/logcat.txt" || echo "No FATAL EXCEPTION in the log."
echo "::endgroup::"
echo "::group::Browser and GeckoView log"
# Every process of the app (main, content, GPU) logs with its own pid.
pids="$(adb shell ps -A -o PID,NAME | awk -v p="$package" '$2 ~ "^"p {print $1}' | paste -sd'|')"
if [ -n "$pids" ]; then
  grep -E "\( *($pids)\)" "$log_dir/logcat.txt" | grep -vE " [VD]/" | tail -400
else
  grep -E "Gecko|$package" "$log_dir/logcat.txt" | tail -400
fi
echo "::endgroup::"

# Screenshots go into the log as small base64 JPEGs in short lines, so they survive log limits.
python3 -m pip install --quiet --user --break-system-packages pillow > /dev/null 2>&1 ||
  echo "Pillow isn't available; screenshots stay full-size PNGs."
for name in "${shots[@]}"; do
  image="$log_dir/$name.png"
  if python3 - "$image" "$log_dir/$name.jpg" <<'PY'
import sys
from PIL import Image
source, target = sys.argv[1], sys.argv[2]
with Image.open(source) as image:
    image = image.convert("RGB")
    image.thumbnail((540, 1200))
    image.save(target, quality=70)
PY
  then
    image="$log_dir/$name.jpg"
  fi
  echo "::group::Screenshot $name"
  base64 -w 1000 "$image" | sed "s/^/SHOT-$name /"
  echo "::endgroup::"
done

echo "::group::Test site requests"
cat "$log_dir/http.log"
echo "::endgroup::"

if grep -q "FATAL EXCEPTION" "$log_dir/logcat.txt"; then
  echo "::error::The browser crashed. See 'Crash reports' above."
  grep -m1 -A 25 "FATAL EXCEPTION" "$log_dir/logcat.txt"
  exit 1
fi
if [ -z "$pid" ]; then
  echo "::error::The browser is no longer running."
  exit 1
fi
if [ "$failures" -gt 0 ]; then
  echo "::error::$failures feature check(s) failed."
  exit 1
fi
echo "The browser is running (pid $pid) after the walkthrough, and every feature check passed."
