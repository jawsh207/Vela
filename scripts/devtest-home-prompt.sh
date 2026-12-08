#!/usr/bin/env bash
# Device test for the first-run prompt: installs Vela without making it the home app, opens it,
# taps the prompt's "Set as home" button and records what Android shows, then picks Vela in
# that dialog and checks Vela holds the home role. $1 is the folder for results.
OUT=${1:-out}
PKG=app.vela.launcher
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null
  adb pull /sdcard/ui.xml "$OUT/ui-$2.xml" > /dev/null
  b=$(python3 - "$OUT/ui-$2.xml" "$1" <<'PY'
import re, sys
xml = open(sys.argv[1]).read()
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n)
    if t and t.group(1).lower() == sys.argv[2].lower():
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)
  echo "tap '$1' at: ${b:-not found}"
  [ -n "$b" ] && adb shell input tap $b
}

adb shell getprop ro.build.version.sdk_full
adb install -r -g vela-test.apk
adb shell cmd role get-role-holders android.app.role.HOME
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null
sleep 10
shot 01-prompt
tap_text "Set as home" 1
sleep 4
shot 02-after-tap
adb shell uiautomator dump /sdcard/ui.xml > /dev/null; adb pull /sdcard/ui.xml "$OUT/ui-2.xml" > /dev/null
grep -o 'text="[^"]*"' "$OUT/ui-2.xml" | head -30
# The role dialog lists the home apps; pick Vela and confirm.
tap_text "Vela" 3; sleep 2
tap_text "Set as default" 4 || true; sleep 3
shot 03-after-choose
echo "== home role holder"; adb shell cmd role get-role-holders android.app.role.HOME
adb logcat -d | grep -iE "role|vela|AndroidRuntime" | tail -150 > "$OUT/logcat-filtered.txt"
