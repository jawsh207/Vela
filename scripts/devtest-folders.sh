#!/usr/bin/env bash
# Device test for folders: makes Vela the home app, builds a folder by dragging apps out of the
# drawer onto each other, opens it, drags an app to another place inside it, then drags one out
# onto an empty cell. Screenshots, the folder's order before and after (from UI dumps) and any
# crash go to $1.
OUT=${1:-out}
PKG=app.vela.launcher
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
dump() { adb shell uiautomator dump /sdcard/ui.xml > /dev/null; adb pull /sdcard/ui.xml "$OUT/ui-$1.xml" > /dev/null; }
# Centre of the first node whose text is $2 in dump $1, or nothing.
at() {
  python3 - "$OUT/ui-$1.xml" "$2" <<'PY'
import re, sys
xml = open(sys.argv[1]).read()
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n)
    if t and t.group(1) == sys.argv[2]:
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
        print((x1 + x2) // 2, (y1 + y2) // 2 - 40)
        break
PY
}
# Labels in reading order (top to bottom, left to right) inside the given vertical band.
order() {
  python3 - "$OUT/ui-$1.xml" "$2" "$3" <<'PY'
import re, sys
xml = open(sys.argv[1]).read(); top, bottom = int(sys.argv[2]), int(sys.argv[3])
found = []
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]+)"', n)
    if not t: continue
    x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
    if top <= y1 <= bottom: found.append(((y1 // 60), x1, t.group(1)))
print(" | ".join(f[2] for f in sorted(found)))
PY
}
dnd() { echo "drag $1,$2 -> $3,$4"; adb shell input draganddrop $1 $2 $3 $4 ${5:-1500}; sleep 3; }

adb shell getprop ro.build.version.sdk_full
adb install -r -g vela-test.apk
adb shell cmd role add-role-holder android.app.role.HOME $PKG 0
adb shell input keyevent KEYCODE_HOME; sleep 10
adb shell input keyevent KEYCODE_HOME; sleep 3
shot 01-home

# Empty cells on the home grid (a 1080x2400 screen, 5 columns): row 2 and row 3.
C1="108 900"; C2="324 900"; C3="540 900"; FREE="756 1300"

open_drawer() { adb shell input swipe 540 1700 540 400 250; sleep 3; }
from_drawer() {  # $1 app label, $2 x y of target cell
  open_drawer; dump d; p=$(at d "$1"); echo "$1 at: $p"
  [ -n "$p" ] && dnd $p $2
}
from_drawer "Settings" "$C1"
from_drawer "Clock" "$C1"
from_drawer "Contacts" "$C1"
from_drawer "Files" "$C1"
adb shell input keyevent KEYCODE_HOME; sleep 2
shot 02-folder-made; dump h; echo "== home: $(order h 0 2100)"

# Open the folder, found by its label.
F=$(at h "Folder"); echo "Folder at $F"
adb shell input tap $F; sleep 3
shot 03-folder-open; dump f1
echo "== folder before: $(order f1 300 2000)"
first=$(order f1 300 2000 | awk -F' [|] ' '{print $2}')
third=$(order f1 300 2000 | awk -F' [|] ' '{print $4}')
a=$(at f1 "$first"); c=$(at f1 "$third")
echo "moving $first ($a) onto $third ($c)"
[ -n "$a" ] && [ -n "$c" ] && dnd $a $c 2500
shot 04-after-reorder; dump f2
echo "== folder after drag inside: $(order f2 300 2000)"
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input tap $F; sleep 3
dump f3; echo "== folder reopened: $(order f3 300 2000)"
shot 05-reopened

# Drag one out onto a free cell, two rows under the folder.
out=$(order f3 300 2000 | awk -F' [|] ' '{print $2}')
b=$(at f3 "$out"); fx=${F% *}; fy=${F#* }
echo "dragging $out ($b) out to $((fx + 400)) $((fy + 500))"
[ -n "$b" ] && dnd $b $((fx + 400)) $((fy + 500)) 3000
sleep 2
shot 06-after-drag-out; dump h2
echo "== home after drag out: $(order h2 0 2100)"
F2=$(at h2 "Folder"); adb shell input tap $F2; sleep 3
dump f4; echo "== folder after drag out: $(order f4 300 2000)"; shot 07-folder-after-out
adb shell input keyevent KEYCODE_BACK; sleep 1

# Uninstall Clock (it was put in the folder above): its icon should leave the folder.
CLOCK=$(adb shell pm list packages | grep -oE "com\.(google\.)?android\.deskclock" | head -1)
echo "== uninstalling $CLOCK for this user"; adb shell pm uninstall -k --user 0 "$CLOCK"
sleep 5; adb shell input keyevent KEYCODE_HOME; sleep 2
dump h3; echo "== home after uninstall: $(order h3 0 2100)"; shot 08-after-uninstall
F3=$(at h3 "Folder"); [ -n "$F3" ] && { adb shell input tap $F3; sleep 3; dump f5; echo "== folder after uninstall: $(order f5 300 2000)"; shot 09-folder-after-uninstall; adb shell input keyevent KEYCODE_BACK; }
grep -c "Unavailable app" "$OUT/ui-h3.xml" "$OUT/ui-f5.xml" 2>/dev/null

echo "== crashes"; adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -60
adb logcat -d | grep -iE "vela|AndroidRuntime" | tail -200 > "$OUT/logcat-filtered.txt"
