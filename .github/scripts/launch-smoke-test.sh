#!/usr/bin/env bash
# Installs the APK on the running emulator and walks through the browser with keyboard
# shortcuts: start, load an article, reader view, find in page, history and a private tab.
# Fails if the app crashed or stopped. Prints crash stack traces, the browser's own log and a
# screenshot of each step (base64 JPEG lines in the log).
set -uo pipefail

apk="$1"
package="io.github.cng605568art.browser"
log_dir="${RUNNER_TEMP:-/tmp}/smoke"
mkdir -p "$log_dir"
shots=()

shot() {
  adb exec-out screencap -p > "$log_dir/$1.png"
  shots+=("$1")
}

keys() {
  adb shell input keycombination "$@"
}

adb install -r -g "$apk"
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

if grep -q "FATAL EXCEPTION" "$log_dir/logcat.txt"; then
  echo "::error::The browser crashed. See 'Crash reports' above."
  grep -m1 -A 25 "FATAL EXCEPTION" "$log_dir/logcat.txt"
  exit 1
fi
if [ -z "$pid" ]; then
  echo "::error::The browser is no longer running."
  exit 1
fi
echo "The browser is running (pid $pid) after the walkthrough."
