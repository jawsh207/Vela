# Vela

A launcher for Android 15 and newer, written in Kotlin with Jetpack Compose.

Vela keeps the home screen quiet: wallpaper, a page of apps and a dock. Everything else is one
gesture away.

## What it does

- **App drawer.** Swipe up on the desktop and the drawer follows your finger; a short drag finishes
  opening it, anything less settles back. Tap the dock to open it too. The drawer has *All apps*,
  search, and tabs you name and fill yourself — the **+** at the end of the tab strip adds one.
- **Desktop pages.** Long-press empty wallpaper to add a page, a widget or the drawer. Swipe between
  pages; the dots above the dock show where you are. Long-press a tile to move it to another page.
- **Drag and drop everywhere.** A long press lifts an icon: drop it on a free cell, on another icon
  to fold the two into a folder, or on the trash can to remove it. The same works from the drawer
  onto the desktop and between the desktop and the dock.
- **Folders.** A folder opens on tap. Rename it, choose a cover (the folder then shows its first
  app's icon and launches it on tap, with a swipe up for the contents), or remove it. A folder keeps
  its last app rather than disbanding, and an empty one disappears.
- **A dock you arrange.** Three to eight slots, each an app or a folder. Reorder by dragging, drop
  an icon on another to fold them, or move icons between the dock and the desktop.
- **Home settings.** Long-press an empty spot, or the gear beside the drawer's search bar. Grid
  size, drawer tabs, feed, gestures, app names, and backup and restore all live here, each on its
  own page. Changing the grid never removes anything: each item keeps its cell if it still fits,
  otherwise it moves to the nearest free cell on its page, then to a page with room, then to a new
  page. Dock icons that no longer fit a smaller dock move to the desktop the same way.
- **Rename and hide apps.** Long-press an app to rename it or hide it from the drawer while it stays
  on the home screen. Type **hidden** in drawer search to bring hidden apps back.
- **App shortcuts.** Long-pressing an app lists the shortcuts it publishes above its actions.
- **Notification dots.** A dot marks any app with a notification. Vela reads which packages have
  one, never the content. The switch and the permission live in Home settings.
- **Gestures.** Double-tap an empty spot to lock the screen, swipe down on home for the notification
  shade. Both need the accessibility service, which Home settings links to. *Lock home screen*
  freezes the layout and stays on until you switch it off; unlocking from an empty spot's menu
  lasts only until you leave home or turn the screen off.
- **Feed.** Switch it on and drag right from the first page: a widget slot you choose, an *Up next*
  card with the next alarm and the coming week of calendar events, then articles grouped by day.
  RSS 2.0, RSS 1.0, Atom and JSON Feed, filed under folders, importable and exportable as OPML.
  Refresh runs on a schedule in the background (or only on Wi-Fi), with a cached copy so the feed is
  there the moment it opens. Stories stay for the window you choose, a week to a year, even after
  their feed stops listing them; starred stories stay until you unstar them.
- **Reading.** Filter to all, unread or starred, and narrow by folder. Star, share, mark read, or
  listen through the system's text-to-speech. Articles open in a reader with headings, quotes,
  pictures and selectable text at a size you choose; if a page can't be read, the original is one
  tap away.
- **Widgets.** A widget with its own setup screen (a weather place, a note) opens it before it is
  placed; backing out of setup leaves the widget out.
- **Work profile.** Work apps appear beside personal ones with the system's work badge, and an app
  installed in both keeps a separate icon, place and name for each.
- **Icons.** Icons follow the icon shape set in the system, including a lettered fallback for apps
  with no icon. Apps that ship a dark symbol on a white tile are redrawn in white on the app's own
  colour so the home screen reads as a set.
- **Backup and restore.** One `.zip` through the system file picker: layout, folders, pages, dock,
  grid, tabs, feeds, renames and hidden apps, gestures. Widgets are not restored, since Android ties
  a placed widget to the install that created it.
- **First run.** If Vela isn't the home app yet it asks once, with a button that opens the system's
  home-app picker.

## Requirements

- Android 15 (API 35) or newer — `minSdk` 35, `targetSdk` 36.
- `compileSdk` 37 with AGP 9.1+ and platform 37, for Material 3 Expressive.
- JDK 17 or newer.

## Build

```bash
./gradlew :app:assembleDebug      # debug APK
./gradlew :app:installDebug       # install on a connected device
./gradlew :app:assembleRelease    # minified release
```

The release build signs itself when these environment variables are set — `KEYSTORE_BASE64` (the
keystore, base64-encoded), `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` — and stays unsigned
when they are not. `KEYSTORE_FILE` points at a keystore on disk instead of using the base64 value.

Every push and pull request is built and its unit tests run (`./gradlew :app:testDebugUnitTest`,
workflow **Build** in `.github/workflows/build.yml`). The tests in `app/src/test` cover the grid
migration, drops and folders, and how the feed keeps articles.

Every `v*` tag builds a signed APK in CI and attaches it to a GitHub release; the workflow is
**Build Release** in `.github/workflows/build-release.yml`.

## Install

Install the APK, then choose Vela as the home app: **Settings → Apps → Default apps → Home app**.
The activity declares `MAIN` + `HOME` + `DEFAULT`, `singleTask`, `stateNotNeeded` and
`excludeFromRecents`.

## Permissions

| Permission | Why | When |
| --- | --- | --- |
| `INTERNET` | Fetch feed sources | install |
| `READ_CALENDAR` | Fill the *Up next* card | asked from the feed; the card works without it |
| `BIND_APPWIDGET` | Host the widget above the feed | granted by the system when you pick a widget |
| `RECEIVE_BOOT_COMPLETED` | Keep a scheduled feed refresh alive across reboots | install |
| Notification access | Which apps have a notification, for the dots | asked from Home settings; package names only |
| Accessibility service | Lock the screen and open the notification shade | asked from Home settings |

Launchable apps come from `LauncherApps` rather than `QUERY_ALL_PACKAGES`, so work-profile apps
appear without a broad package-visibility permission.

## Layout

```
app/src/main/java/app/vela/launcher/
├── MainActivity.kt              home entry point, edge to edge
├── VelaAccessibilityService.kt  lock the screen, open notifications
├── VelaNotificationListener.kt  packages with notifications, for the dots
├── Graph.kt                     process-wide service locator
├── data/     models, home layout and drop resolution, installed apps, DataStore preferences
├── feed/     feed parsing, fetch and cache, scheduled refresh, discovery, OPML, reader, agenda
├── ui/       home surface and grid, drawer, folders, feed, reader, settings, widgets, theme
└── util/     formatting, launching, thumbnails, backup, speech, files, home role, icons
```

The bundled typeface is licensed under the SIL OFL 1.1 — see [NOTICE](NOTICE) and
[licenses/OFL-1.1.txt](licenses/OFL-1.1.txt).

## License

Apache License 2.0 — see [LICENSE](LICENSE).
