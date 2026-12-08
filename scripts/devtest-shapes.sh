#!/usr/bin/env bash
# Device test for icon shapes: installs Vela, makes it the home app, then sends each shape to its
# customization provider exactly as Wallpaper & style does (an update to /shape with shape_key),
# and saves a screenshot, the provider's shape list and Vela's log after each. Run by
# .github/workflows/device-test.yml with an emulator attached; $1 is the folder for results.
OUT=${1:-out}
PKG=app.vela.launcher
URI=content://$PKG.grid_control
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }

adb root; sleep 5; adb wait-for-device
adb shell getprop ro.build.fingerprint
adb shell getprop ro.build.version.sdk_full
adb install -r -g vela-test.apk
adb shell cmd role add-role-holder android.app.role.HOME $PKG 0
adb shell cmd role get-role-holders android.app.role.HOME
adb shell input keyevent KEYCODE_HOME
sleep 12
# Close the "set as home" prompt or anything else on top, then home again.
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input keyevent KEYCODE_HOME; sleep 4
shot 01-start
echo "== system icon mask"; adb shell cmd overlay list android | head -40
echo "== shape_options before"; adb shell content query --uri $URI/shape_options

n=2
for key in arch square four_sided_cookie; do
  echo "== send $key"
  adb shell content update --uri $URI/shape --bind shape_key:s:$key
  sleep 6
  echo "== shape_options after $key"; adb shell content query --uri $URI/shape_options
  shot "0$n-$key"; n=$((n+1))
done

# As on a phone: Vela in the background (another app open) while the picker sends the shape,
# then back home. Wallpaper & style is a separate app, so Vela is stopped but alive meanwhile.
adb shell am start -a android.settings.SETTINGS; sleep 8
adb shell content update --uri $URI/shape --bind shape_key:s:arch
sleep 3
adb shell am start -a android.settings.SETTINGS; sleep 40
adb shell input keyevent KEYCODE_HOME; sleep 5
shot "0$n-background-arch"; n=$((n+1))
echo "== shape_options after background arch"; adb shell content query --uri $URI/shape_options | grep -o "shape_key=[a-z_]*, shape_title=[^,]*" ; adb shell content query --uri $URI/shape_options | grep -c "is_default=true"

# The same pick must survive Vela being restarted.
adb shell am force-stop $PKG
adb shell input keyevent KEYCODE_HOME; sleep 10
shot "0$n-after-restart"; n=$((n+1))

# Open the drawer to see icons there too.
adb shell input swipe 540 1900 540 500 300; sleep 3
shot "0$n-drawer"

adb logcat -d > "$OUT/logcat-all.txt"
PID=$(adb shell pidof $PKG | tr -d '\r')
adb logcat -d --pid="$PID" > "$OUT/logcat-vela.txt" 2>/dev/null || true
grep -iE "vela|AndroidRuntime|FATAL" "$OUT/logcat-all.txt" | tail -300 > "$OUT/logcat-filtered.txt"
