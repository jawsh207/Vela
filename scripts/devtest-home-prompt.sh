#!/usr/bin/env bash
# Device test for becoming the home app: installs Vela without making it the home app, opens it
# from the app list twice (Android's dialog should show each time), picks Vela, then opens it again
# (Vela's settings should show). $1 is the folder for results.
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
open_vela() { adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null; sleep 6; }
texts() { adb shell uiautomator dump /sdcard/ui.xml > /dev/null; adb pull /sdcard/ui.xml "$OUT/ui-$1.xml" > /dev/null; grep -o 'text="[^"]*"' "$OUT/ui-$1.xml" | grep -v 'text=""' | head -15; }
echo "== holder before"; adb shell cmd role get-role-holders android.app.role.HOME
echo "== open 1 (not home): expect Android's dialog"; open_vela; shot 01-open1; texts 1
tap_text "Cancel" c1; sleep 3
echo "== open 2 (still not home): expect the dialog again"; open_vela; shot 02-open2; texts 2
tap_text "Vela" v; sleep 2; tap_text "Set as default" s; sleep 6
echo "== holder after"; adb shell cmd role get-role-holders android.app.role.HOME
shot 03-after-set; echo "== screen after set"; texts 3
adb shell input keyevent KEYCODE_HOME; sleep 3
echo "== open 3 (home now): expect Vela's settings"; open_vela; shot 04-open3; texts 4
echo "== rotate-free rebuild check: home press then screen"; adb shell input keyevent KEYCODE_HOME; sleep 3; shot 05-home; texts 5
adb logcat -d | grep -iE "role|vela|AndroidRuntime" | tail -150 > "$OUT/logcat-filtered.txt"
