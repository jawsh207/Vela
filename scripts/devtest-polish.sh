#!/usr/bin/env bash
# Device test for the drop bar, the sliding dock, folder sizes and drawer tabs: holds a finger down
# mid-drag (with input motionevent) to screenshot the bar and the dock while they show, drops a
# home icon on Remove, opens a two-app folder, makes two drawer tabs, adds an app to one from its
# Add apps tile, and drags the tabs into a new order in Home settings. Results go to $1.
OUT=${1:-out}
PKG=app.vela.launcher
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
dump() { adb shell uiautomator dump /sdcard/ui.xml > /dev/null; adb pull /sdcard/ui.xml "$OUT/ui-$1.xml" > /dev/null; }
# Centre of the first node whose text or content-desc is $2 in dump $1 (minus $3 px up, default 40).
at() {
  python3 - "$OUT/ui-$1.xml" "$2" "${3:-40}" <<'PY'
import re, sys
xml = open(sys.argv[1]).read()
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n); d = re.search(r' content-desc="([^"]*)"', n)
    if (t and t.group(1) == sys.argv[2]) or (d and d.group(1) == sys.argv[2]):
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
        print((x1 + x2) // 2, (y1 + y2) // 2 - int(sys.argv[3]))
        break
PY
}
texts() { grep -o 'text="[^"]*"' "$OUT/ui-$1.xml" | grep -v 'text=""' | sed 's/text=//' | tr '\n' ' '; echo; }
down() { adb shell input motionevent DOWN $1 $2; }
move() { adb shell input motionevent MOVE $1 $2; }
up() { adb shell input motionevent UP $1 $2; }
# Press at $1 $2, hold for a long press, then walk to $3 $4 in steps and stay there (finger down).
hold_to() {
  down $1 $2; sleep 1.2
  for i in 1 2 3 4 5 6 7 8; do
    move $(( $1 + ($3 - $1) * i / 8 )) $(( $2 + ($4 - $2) * i / 8 )); sleep 0.08
  done
  sleep 0.6
}
dnd() { adb shell input draganddrop $1 $2 $3 $4 ${5:-1500}; sleep 3; }

adb shell getprop ro.build.version.sdk_full
adb install -r -g vela-test.apk
adb shell cmd role add-role-holder android.app.role.HOME $PKG 0
adb shell input keyevent KEYCODE_HOME; sleep 10
adb shell input keyevent KEYCODE_HOME; sleep 3

open_drawer() { adb shell input swipe 540 1700 540 400 250; sleep 3; }
from_drawer() { open_drawer; dump d; p=$(at d "$1"); echo "$1 at: $p"; [ -n "$p" ] && dnd $p $2; }

# Two apps for a folder and one loose icon.
from_drawer "Settings" "200 1100"
from_drawer "Files" "600 1500"
from_drawer "Contacts" "900 1100"
adb shell input keyevent KEYCODE_HOME; sleep 2
dump h; echo "== home: $(texts h)"

# A slow drag running in the background, screenshot $5 seconds in (while still moving).
drag_shot() {  # x1 y1 x2 y2 seconds-before-shot name [duration ms]
  adb shell input draganddrop $1 $2 $3 $4 ${7:-5000} &
  sleep $5; shot $6; dump $6; wait; sleep 3
}

# 1. Drop bar while a home icon is dragged up, and the drop on Remove (left half).
c=$(at h "Contacts"); echo "Contacts at $c"
drag_shot $c 250 120 4.2 01-bar-home
echo "== bar while dragging a home icon: $(texts 01-bar-home)"
dump h2; echo "== home after drop on Remove: $(texts h2)"

# 2. Dock: carry the first dock icon slowly to the fourth place.
dock_y=2173
drag_shot 130 $dock_y 760 $dock_y 4.4 02-dock-sliding 5000
shot 03-dock-after

# 3. Folder from Settings and Files: Files dropped right on Settings, resting there.
dump h3; s=$(at h3 "Settings"); f=$(at h3 "Files"); echo "Settings $s Files $f"
[ -n "$s" ] && [ -n "$f" ] && dnd $f $s 3000
dump h4; echo "== home: $(texts h4)"
F=$(at h4 "Folder"); [ -n "$F" ] && { adb shell input tap $F; sleep 3; shot 04-folder-two-apps; adb shell input keyevent KEYCODE_BACK; sleep 1; }

# 3b. Uninstall: Vela is the one app here that isn't built in. Drag it from the drawer onto the
# bar's Uninstall (the right half), screenshot Android's prompt, and cancel it.
open_drawer; dump dv; v=$(at dv "Vela"); echo "Vela at $v"
if [ -n "$v" ]; then
  drag_shot $v 800 120 4.4 04b-bar-drawer
  echo "== bar while dragging Vela from the drawer: $(texts 04b-bar-drawer)"
  sleep 2; shot 04c-uninstall-prompt; dump up; echo "== after drop on Uninstall: $(texts up)"
  p=$(at up "Cancel" 0); [ -n "$p" ] && adb shell input tap $p || adb shell input keyevent KEYCODE_BACK
  sleep 2; adb shell pm list packages | grep -c app.vela.launcher
fi
adb shell input keyevent KEYCODE_HOME; sleep 2

# 4. Drawer tabs: make "Alpha" and "Beta" from the drawer's + .
make_tab() {
  open_drawer; dump t; p=$(at t "New tab" 0)
  [ -z "$p" ] && { sleep 2; dump t; p=$(at t "New tab" 0); }
  echo "New tab at $p"
  [ -n "$p" ] && adb shell input tap $p; sleep 2
  adb shell input text "$1"; sleep 1
  dump t2; p=$(at t2 "Create" 0); [ -n "$p" ] && adb shell input tap $p; sleep 2
}
make_tab Alpha
adb shell input keyevent KEYCODE_HOME; sleep 2
make_tab Beta
shot 05-empty-tab; dump t3; echo "== in tab Beta: $(texts t3)"
p=$(at t3 "Add apps"); echo "Add apps at $p"
[ -n "$p" ] && adb shell input tap $p; sleep 3
shot 06-tab-checklist; dump t4
p=$(at t4 "Clock" 0); [ -n "$p" ] && adb shell input tap $p; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 2
shot 07-tab-with-clock; dump t5; echo "== tab Beta after adding: $(texts t5)"
adb shell input keyevent KEYCODE_HOME; sleep 2

# 5. Reorder tabs in Home settings: drag Alpha's handle below Beta.
adb shell am start -n $PKG/.SetDefaultHomeActivity; sleep 4
dump s1; p=$(at s1 "Drawer tabs" 0); [ -n "$p" ] && adb shell input tap $p; sleep 3
dump s2; echo "== tabs before: $(texts s2)"
a=$(at s2 "Alpha" 0); b=$(at s2 "Beta" 0); echo "Alpha $a Beta $b"
if [ -n "$a" ] && [ -n "$b" ]; then
  ay=${a#* }; by=${b#* }
  adb shell input swipe 110 $ay 110 $(( by + 70 )) 1500; sleep 2
fi
dump s3; echo "== tabs after: $(texts s3)"; shot 09-tabs-after
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1
open_drawer; dump t6; echo "== drawer tab strip: $(texts t6 | head -c 300)"

# 6. Reader share menu is covered by the build only (needs a feed).
echo "== crashes"; adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -60
