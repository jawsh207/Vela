# Vela

An experimental launcher built from scratch for Android 16 and 17, the versions Loom supports, written in Kotlin with Jetpack Compose.

Vela keeps the home screen quiet: wallpaper, a page of apps and a dock. Everything else is one
gesture away.

## Screenshots

<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="200" alt="Home screen with a clock widget, apps, a folder and the dock"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="200" alt="App drawer"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="200" alt="An app's long-press menu">

<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="200" alt="Feed page"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="200" alt="Reading an article"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="200" alt="Grid settings">

<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="200" alt="App drawer in the dark theme">

Taken on an Android 16 emulator with a made-up feed.

## What it does

- **App drawer.** Swipe up on the desktop and the drawer follows your finger; a short drag finishes
  opening it, anything less settles back. Tap the dock to open it too. The drawer has *All apps*,
  search, and tabs you name and fill yourself — the **+** at the end of the tab strip adds one,
  and the **Add apps** tile at the end of a tab chooses the apps in it. Home settings › Drawer tabs
  puts tabs in order: drag one by its handle.
- **Desktop pages.** Drag something past the last page to make a new one; a
  page with nothing left on it goes. Long-press empty wallpaper to add a widget or open the drawer. Swipe between
  pages; the dots above the dock show where you are. Drag a tile to the side of the screen to carry
  it to another page, or long-press it to pick one.
- **Drag and drop everywhere.** A long press lifts an icon: drop it on a free cell, or on another
  icon to fold the two into a folder. While it's in the air a bar across the top offers *Remove*
  (off the home screen, out of the dock or out of its folder) and *Uninstall* (apps that aren't
  built into the system; Android asks to confirm). The same works from the drawer onto the desktop,
  where the bar offers *Uninstall* only, and between the desktop and the dock.
- **Long-press menus.** Holding any icon (home screen, dock, drawer, inside a folder) opens a small
  menu beside it, as in a classic launcher: the app's own shortcuts first (*New message*, *New
  note*), then its actions, which stay in view however many shortcuts there are.
- **Folders.** A folder opens as a card of its apps over the home screen, only as wide as they
  need (one to four columns), and its icon centres two or three apps. Its ⋮ menu renames it,
  makes it a cover folder (it then shows its first app's icon and launches it on tap, with a swipe
  up for the contents), or removes it; holding an app inside offers *Remove from folder*. Keep
  holding and move to drag the app to a new place in the folder, or past the folder's edge to drop
  it on the home screen. A folder keeps its last app rather than disbanding, and an empty one
  disappears.
- **Uninstalled apps** disappear from the home screen, the dock and folders, along with their pinned
  shortcuts. Apps that are only switched off for a while (a paused work profile, a locked Private
  Space) keep their places.
- **A dock you arrange.** Three to eight slots, each an app or a folder, sitting on the wallpaper
  at home screen size. Drag an icon and the others slide aside to show where it will land; hold
  it on another icon's middle to fold the two, or carry it out to the desktop.
- **Home settings.** Long-press an empty spot, or the gear beside the drawer's search bar. Grid
  size, notification dots, app names, new apps on the home screen, drawer tabs, the feed, gestures,
  rotation, the home screen lock, backup and restore, and the open source licences all live here. Changing the grid never removes anything: each item keeps its cell if it still fits,
  otherwise it moves to the nearest free cell on its page, then to a page with room, then to a new
  page. Dock icons that no longer fit a smaller dock move to the desktop the same way.
- **Shortcuts from other apps.** A browser's, contact's or chat's *Add to home screen* asks once
  and puts the shortcut where there's room. Long-pressing an app lists the shortcuts it publishes.
- **New apps on the home screen.** With *Add new apps to home screen* on, a newly installed app gets
  an icon where there's room.
- **Rename and hide apps.** Long-press an app to rename it or hide it from the drawer while it stays
  on the home screen. Type **hidden** in drawer search to bring hidden apps back.
- **Notification dots.** A dot marks any app with a notification. Vela reads which packages have
  one, never the content. The switch and the permission live in Home settings.
- **Gestures.** Double-tap an empty spot to lock the screen, swipe down on home for the notification
  shade. Both need the accessibility service, which Home settings links to. *Lock home screen*
  freezes the layout and stays on until you switch it off; unlocking from an empty spot's menu
  lasts only until you leave home or turn the screen off.
- **Feed.** Switch it on and drag right from the first page: a widget slot you choose, a *Coming up*
  card with the next alarm and the coming week of calendar events (updated as they change), then
  articles grouped by day.
  RSS 2.0, RSS 1.0, Atom and JSON Feed, filed under folders, importable and exportable as OPML.
  Refresh runs on a schedule in the background (or only on Wi-Fi), with a cached copy so the feed is
  there the moment it opens. Stories stay for the window you choose, a week to a year, even after
  their feed stops listing them; starred stories stay until you unstar them.
- **Reading.** Filter to all, unread or starred, and narrow by folder. Star, share, mark read, or
  listen through the system's text-to-speech. Listening pauses music, can be paused itself, and picks up where it left off. Articles open in a reader with headings, quotes,
  pictures and selectable text at a size you choose; if a page can't be read, the original is one
  tap away.
  A widget with its own setup screen (a weather place, a note) opens it before it is
  placed; backing out of setup leaves the widget out.
- **Work profile and Private Space.** Work apps appear beside personal ones with a briefcase badge,
  and an app installed in both keeps a separate icon, place and name for each. A switch at the end
  of *All apps* pauses work apps. Private Space has its own section there: locked, it shows only
  its row; unlocked, its apps. Its apps never appear in tabs or search.
- **Widgets.** Hold a widget in the picker and drag it onto any page. It takes the cells its size
  asks for, and its edges can be dragged once it lands, or later with *Resize widget* in its menu.
- **Looks like the rest of the family.** Settings, sheets and lists use the same grouped cards,
  headings, search bar and colours as Calendar, Contacts, Dialtone and Notes.
- **Icons.** Every icon (home screen, dock, drawer, folders, shortcuts) takes the shape picked in
  Wallpaper & style, the way Loom's do: Vela reads the shape the picker applies to the system and
  redraws its icons as soon as it changes, and also answers newer pickers that ask the home app
  for its shapes directly. Older, non-adaptive icons sit on a white tile of the same shape.
  If a pick doesn't change the icons after switching launchers, force-stop Wallpaper & style
  (Settings → Apps) and open it again: it keeps talking to the launcher it found when it first
  opened until it is closed.
  Apps that ship a dark symbol on a white tile are redrawn in white on the app's own colour so the
  home screen reads as a set.
- **Backup and restore.** One `.zip` through the system file picker: layout, folders, pages, dock,
  widgets, grid, tabs, feeds with read and starred stories, renames and hidden apps, and every
  setting. Android ties a placed widget to the install that created it, so restored widgets come
  back as placeholders you tap once to set up.
- **Becoming the home app.** Opening Vela from an app list while it isn't the home app shows
  Android's "set as default home app" dialog, every time, as Loom does. If Android won't show the
  dialog (it stops after it has been turned down a few times), Settings' Default apps page opens
  instead. When Vela already is the home app, its icon opens Vela's settings.

## Requirements

- Android 16 (API 36) or Android 17 — `minSdk` 36, `targetSdk` 36. These are the versions Loom supports.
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
workflow **Build** in `.github/workflows/build.yml`), after `python3 scripts/check-docs.py` checks
that every file and declaration is described. The tests in `app/src/test` cover the grid
migration, drops and folders, drawer tab keys, and how the feed keeps articles.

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
| `READ_CALENDAR` | Fill the *Coming up* card | asked from the feed; the card works without it |
| `ACCESS_HIDDEN_PROFILES` | See Private Space, to list it in the drawer and lock or unlock it | granted to the home app |
| `BIND_APPWIDGET` | Host the widget above the feed | granted by the system when you pick a widget |
| `RECEIVE_BOOT_COMPLETED` | Keep a scheduled feed refresh alive across reboots | install |
| `REQUEST_DELETE_PACKAGES` | Open Android's uninstall prompt from the drop bar | install; Android still asks before uninstalling |
| Notification access | Which apps have a notification, for the dots | asked from Home settings; package names only |
| Accessibility service | Lock the screen and open the notification shade | asked from Home settings |

Launchable apps come from `LauncherApps` rather than `QUERY_ALL_PACKAGES`, so work-profile apps
appear without a broad package-visibility permission. Everything is in English for now, kept in
`app/src/main/res/values/strings.xml` so it can be translated.

## Layout

```
app/src/main/java/app/vela/launcher/
├── MainActivity.kt              home entry point, edge to edge
├── PinShortcutActivity.kt       "Add to home screen" requests from other apps
├── SetDefaultHomeActivity.kt    Vela's icon in app lists: asks to be the home app
├── VelaAccessibilityService.kt  lock the screen, open notifications
├── VelaNotificationListener.kt  packages with notifications, for the dots
├── Graph.kt                     what lives as long as the app: settings, apps, feed
├── data/     models, layout rules, installed apps and profiles, saved settings
├── feed/     feed parsing, fetch and cache, read marks, scheduled refresh, OPML, reader, agenda
├── ui/       the ViewModel, home surface and grid, drawer, sheets, feed, reader, settings, widgets
└── util/     formatting, launching, thumbnails, backup, speech, files, home role, icons
```

[docs/HOW-IT-WORKS.md](docs/HOW-IT-WORKS.md) explains each part in plain words, and
[CONTRIBUTING.md](CONTRIBUTING.md) has the rules every change follows.

The bundled typeface is licensed under the SIL OFL 1.1 — see [NOTICE](NOTICE) and
[licenses/OFL-1.1.txt](licenses/OFL-1.1.txt). [NOTICE](NOTICE) also credits the libraries Vela uses
and the pieces that come from Loom and from Android's own launcher.

## Zapstore

Vela is set up for [Zapstore](https://zapstore.dev), the Nostr app store. `zapstore.yaml` is
the listing: where releases come from (each GitHub release's signed `vela-vX.Y.Z.apk` and its notes)
and the text the store shows.

Releases reach Zapstore through **Actions › Zapstore publish**, run from a phone after each
release. It needs a signer app that holds your Nostr key, such as Amber or nsec.app:

1. In the signer, make a bunker connection and copy its `bunker://` link.
2. Here, under **Settings › Secrets and variables › Actions**, add it as a secret named
   `SIGN_WITH`. The same link works for every app and every run.
3. Open **Actions › Zapstore publish › Run workflow**, give your `npub` and run it. Keep the
   signer open: it asks you to approve the connection, within three minutes, then each
   signature.

The first run also claims the app for your key, signing Zapstore's claim with the release key
from this repository's secrets; the key never leaves the run. A claim lasts about two years.
The run builds Zapstore's own publishing tool, zsp, with one added file
(`.github/zapstore/ci_proof_signer.go`) that does that signing. The listing shows on zapstore.dev a few minutes
after a run. **Dry run** checks everything (listing, APK, claim) without a signer and sends
nothing.

**Zapstore claim** does the claim alone, for the **Claim this app** button on zapstore.dev:
paste the message it asks you to sign into **Actions › Zapstore claim › Run workflow**, then
copy the `signature:` and `cert:` lines from the run's summary back into the claim dialog.

## License

Apache License 2.0 — see [LICENSE](LICENSE).
