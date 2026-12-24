#!/usr/bin/env python3
"""Takes Vela's store screenshots on an emulator. Used by .github/workflows/screenshots.yml.

The emulator runs an AOSP system image, so the home screen and drawer show Android's own apps and
nothing from Google. Vela becomes the home app; the script puts a widget, a few apps and a folder on
the home screen, makes a drawer tab, opens an app's long-press menu, Home settings and the grid
page, turns the feed on with a made-up feed (scripts/screenshots-feed, served from here to the
emulator as 10.0.2.2:8000), opens it and an article, and finishes with the drawer in the dark
theme. The pictures go to OUT_DIR/shots; a picture and a list of what is on the screen for every step
stay in OUT_DIR for checking a run. A step that fails is noted, and the others still run.

usage: screenshots.py OUT_DIR VELA_APK
"""
import functools
import http.server
import re
import shutil
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
from datetime import datetime, timedelta, timezone
from email.utils import format_datetime
from pathlib import Path

PKG = "app.vela.launcher"
OUT = Path(sys.argv[1]).resolve()
APK = sys.argv[2]
SHOTS = OUT / "shots"
FEED = "http://10.0.2.2:8000/rss.xml"
steps = 0
shots = 0


def log(message):
    print(message, flush=True)


def adb(*args):
    try:
        r = subprocess.run(["adb", *args], capture_output=True, text=True, timeout=180)
    except subprocess.TimeoutExpired:
        return ""
    return r.stdout + r.stderr


def sh(command):
    return adb("shell", command)


def key(name, wait=2.0):
    sh(f"input keyevent KEYCODE_{name}")
    time.sleep(wait)


def picture(path):
    """Taken from the emulator's side: screencap inside it can crash the software GPU's compositor."""
    adb("emu", "screenrecord", "screenshot", str(path))


def snap(name):
    """What is on the screen now: a list of elements with their text, description and bounds."""
    global steps
    steps += 1
    base = OUT / f"{steps:02d}-{name}"
    picture(base.with_suffix(".png"))
    sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml > /dev/null 2>&1")
    nodes = []
    try:
        for e in ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml")).iter("node"):
            nodes.append({"text": e.get("text", ""), "desc": e.get("content-desc", ""),
                          "bounds": [int(x) for x in re.findall(r"\d+", e.get("bounds", "[0,0][0,0]"))]})
    except ET.ParseError:
        log(f"  !! nothing could be read from the screen at {name}")
    base.with_suffix(".txt").write_text("\n".join(
        f"{n['bounds']} {n['text']!r} {n['desc']!r}" for n in nodes if n["text"] or n["desc"]))
    return nodes


def find(nodes, pattern):
    rx = re.compile(pattern, re.I)
    return next((n for n in nodes if rx.search(n["text"]) or rx.search(n["desc"])), None)


def center(node):
    x1, y1, x2, y2 = node["bounds"]
    return (x1 + x2) // 2, (y1 + y2) // 2


def tap(node, wait=2.0):
    x, y = center(node)
    sh(f"input tap {x} {y}")
    time.sleep(wait)


def tap_match(pattern, name, wait=2.0, tries=3):
    """Taps the first element whose text or description matches; says whether there was one."""
    for _ in range(tries):
        node = find(snap(name), pattern)
        if node:
            tap(node, wait)
            return True
        time.sleep(1.5)
    log(f"  !! nothing matching /{pattern}/ at {name}")
    return False


def scroll_to(pattern, name):
    """Scrolls a list down until something matches."""
    for _ in range(6):
        node = find(snap(name), pattern)
        if node:
            return node
        sh(f"input swipe {W // 2} {H * 7 // 10} {W // 2} {H * 4 // 10} 400")
        time.sleep(1.5)
    log(f"  !! nothing matching /{pattern}/ at {name}")
    return None


def type_text(text):
    sh("input text '" + text.replace(" ", "%s") + "'")
    time.sleep(1.5)


def shot(name):
    """Saves the screen as the next numbered picture, with a tidy status bar."""
    global shots
    sh("settings put global sysui_demo_allowed 1")
    for extra in ("-e command enter", "-e command clock -e hhmm 1000",
                  "-e command battery -e level 100 -e plugged false",
                  "-e command network -e wifi show -e level 4 -e fully true",
                  "-e command network -e mobile hide",
                  "-e command notifications -e visible false"):
        sh(f"am broadcast -a com.android.systemui.demo {extra} > /dev/null")
    time.sleep(1)
    shots += 1
    picture(SHOTS / f"{shots:02d}-{name}.png")
    log(f"shot {shots:02d}-{name}")


def go_home():
    """To the first page: Home closes what is open, and pressed again goes there."""
    key("HOME", 1.5)
    key("HOME", 2)


def open_drawer(name):
    for _ in range(3):
        sh(f"input swipe {W // 2} {H * 7 // 10} {W // 2} {H // 6} 250")
        time.sleep(3)
        nodes = snap(name)
        if find(nodes, r"^search apps$"):
            return nodes
        go_home()
    log(f"  !! the drawer didn't open at {name}")
    return []


def icon_of(nodes, app):
    """The middle of an app's icon, which sits above its name."""
    node = find(nodes, f"^{app}$")
    if not node:
        return None
    x, _ = center(node)
    return x, node["bounds"][1] - int(H * 0.018) if node["text"] else center(node)[1]


def drag_from_drawer(app, x, y, rest=1500):
    """Drags [app] out of the drawer onto the home screen at x, y."""
    at = icon_of(open_drawer(f"drag-{app}"), app)
    if at:
        sh(f"input draganddrop {at[0]} {at[1]} {x} {y} {rest}")
        time.sleep(3)
    else:
        log(f"  !! no {app} in the drawer")
    go_home()


def open_settings(name):
    sh(f"am start -n {PKG}/.SetDefaultHomeActivity > /dev/null")
    time.sleep(3)
    return snap(name)


def serve_feed():
    """Serves the made-up feed, dated from now so its stories are always new."""
    folder = OUT / "feed"
    shutil.copytree(Path(__file__).parent / "screenshots-feed", folder, dirs_exist_ok=True)
    now = datetime.now(timezone.utc)
    rss = (folder / "rss.xml").read_text()
    rss = re.sub(r"\{HOURS_AGO_(\d+)\}", lambda m: format_datetime(now - timedelta(hours=int(m[1]))), rss)
    (folder / "rss.xml").write_text(rss)
    handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=str(folder))
    threading.Thread(target=http.server.ThreadingHTTPServer(("", 8000), handler).serve_forever, daemon=True).start()


def set_up():
    """Installs Vela, makes it the home app and waits until it shows."""
    sh("settings put global window_animation_scale 0; settings put global transition_animation_scale 0")
    # The emulator's SIM menu and web test page aren't apps a phone shows.
    for extra in ("com.android.stk", "org.chromium.webview_shell"):
        sh(f"pm disable-user --user 0 {extra}")
    log(adb("install", "-r", "-g", APK))
    sh(f"cmd role add-role-holder --user 0 android.app.role.HOME {PKG} 0")
    # Lets widgets be placed without Android's question, which a script can't count on answering.
    sh(f"appwidget grantbind --package {PKG} --user 0")
    # Gesture navigation, as on a phone set up today.
    sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural")
    time.sleep(5)
    for _ in range(10):
        go_home()
        time.sleep(6)
        if PKG in sh("dumpsys activity activities | grep -E 'topResumedActivity' | head -1"):
            return
    log("  !! Vela never came to the front")


def home_screen():
    sh(f"input swipe {W // 2} {H * 45 // 100} {W // 2} {H * 45 // 100} 1000")
    time.sleep(2)
    if tap_match(r"^add a widget$", "home-menu", wait=5):
        node = scroll_to(r"^digital", "widget-picker")
        if node:
            tap(node, 4)
            snap("widget-placed")
        # The first touch only puts the resize frame away.
        sh(f"input tap {W // 2} {H * 60 // 100}")
        time.sleep(1)
    go_home()
    row = H * 62 // 100
    for i, app in enumerate(("Settings", "Contacts", "Search", "Calendar")):
        drag_from_drawer(app, W * (2 * i + 1) // 10, row)
    # Two apps on one spot make a folder.
    drag_from_drawer("Files", W * 9 // 10, row)
    at = icon_of(snap("home-folder"), "Files")
    if at:
        drag_from_drawer("Camera", at[0], at[1], rest=2500)
    shot("home")


def drawer():
    open_drawer("drawer")
    shot("drawer")
    if tap_match(r"^new tab$", "new-tab"):
        type_text("Tools")
        tap_match(r"^create$", "new-tab-create")
        if tap_match(r"^add apps$", "tab-empty", wait=3):
            for app in ("Camera", "Clock", "Files", "Settings"):
                node = scroll_to(f"^{app}$", f"tab-{app}")
                if node:
                    tap(node, 1)
            key("BACK")
        shot("drawer-tab")
    go_home()
    # The drawer opens on the tab used last.
    open_drawer("drawer-again")
    tap_match(r"^all apps$", "drawer-all")
    at = icon_of(snap("drawer-menu"), "Contacts")
    if at:
        sh(f"input swipe {at[0]} {at[1]} {at[0]} {at[1]} 1500")
        time.sleep(2)
        shot("app-menu")
    go_home()


def settings():
    open_settings("settings")
    shot("settings")
    node = scroll_to(r"^grid$", "settings-grid")
    if node:
        tap(node, 3)
        shot("grid")
    go_home()


def feed():
    open_settings("settings-feed")
    node = scroll_to(r"^feed$", "settings-feed-row")
    if not node:
        return
    tap(node, 3)
    node = scroll_to(r"^feed page$", "feed-switch")
    if node:
        tap(node)
    node = scroll_to(r"^feed sources$", "feed-sources-row")
    if node:
        tap(node, 3)
        # The feeds Vela suggests are real sites; the pictures only show the made-up one.
        for _ in range(8):
            node = find(snap("feed-sources"), r"^remove ")
            if not node:
                break
            tap(node, 1.5)
        if tap_match(r"^add a feed$", "feed-add"):
            tap_match(r"^name$", "feed-add-name", wait=1)
            type_text("Field Notes")
            tap_match(r"^https://example.com$", "feed-add-address", wait=1)
            type_text(FEED)
            tap_match(r"^add$", "feed-add-ok", wait=6)
    go_home()
    sh(f"input swipe {W // 6} {H // 2} {W * 9 // 10} {H // 2} 350")
    time.sleep(12)
    shot("feed")
    if tap_match(r"tide pools", "feed-article", wait=8):
        shot("article")
    go_home()


def dark():
    sh("cmd uimode night yes")
    time.sleep(4)
    go_home()
    open_drawer("drawer-dark")
    shot("drawer-dark")
    sh("cmd uimode night no")


def main():
    for part in (home_screen, drawer, settings, feed, dark):
        log(f"== {part.__name__}")
        try:
            part()
        except Exception as error:  # noqa: BLE001 - one part failing mustn't cost the others
            log(f"  !! {part.__name__} stopped: {error!r}")
    log("== crashes")
    log(adb("logcat", "-d", "-b", "crash")[-4000:])


if __name__ == "__main__":
    SHOTS.mkdir(parents=True, exist_ok=True)
    serve_feed()
    size = re.findall(r"(\d+)x(\d+)", sh("wm size"))
    W, H = map(int, size[-1]) if size else (1080, 2400)
    set_up()
    main()
