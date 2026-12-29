
set +e
P=app.vela.launcher
host() { echo "--- $1"; adb shell dumpsys appwidget | tr -d '\r' | sed -n '/^Hosts:/,/^Grants:/p' | grep -A8 "$P" ; }
pic() { adb emu screenrecord screenshot "$PWD/out/check-$1.png" >/dev/null; }
adb shell am force-stop com.android.settings
adb shell input keyevent KEYCODE_HOME; sleep 3
PID1=$(adb shell pidof $P); echo "pid $PID1"
host "on the home screen"; pic 1-home
adb shell am start -a android.settings.SETTINGS >/dev/null; sleep 5
host "away in Settings"
adb shell input keyevent KEYCODE_HOME; sleep 4
host "back on the home screen"; pic 2-back
adb shell input keyevent KEYCODE_SLEEP; sleep 4; host "screen off"
adb shell input keyevent KEYCODE_WAKEUP; sleep 2; adb shell wm dismiss-keyguard; sleep 4; host "screen on"
for m in yes no yes no; do adb shell cmd uimode night $m; sleep 4; pic "3-night-$m"; done
D=$(adb shell wm density | grep -oE '[0-9]+' | head -1); adb shell wm density $((D+60)); sleep 5; pic 4-density; adb shell wm density reset; sleep 5; pic 5-density-back
for i in $(seq 1 15); do adb shell am start -a android.settings.SETTINGS >/dev/null; sleep 1; adb shell input keyevent KEYCODE_HOME; sleep 1; done
host "after 15 rounds"; pic 6-end
echo "pid $PID1 -> $(adb shell pidof $P)"
echo "--- placed widgets"; adb shell dumpsys appwidget | tr -d '\r' | sed -n '/^Widgets:/,/^Hosts:/p' | head -60
echo "--- crashes"; adb logcat -d -b crash | grep -A25 "$P"
echo "--- widget log"; adb logcat -d | grep -E "VelaWidgetHost|Widget host dead|AppWidgetHostView" | tail -20
