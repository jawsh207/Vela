# Vela

A launcher for Android 15 and newer, built from scratch in Kotlin and Jetpack Compose.

Vela keeps the home screen quiet: wallpaper, a desktop grid and a five-app dock. Everything else is
one gesture away.

- **Swipe up → app drawer.** Swipe up on the desktop and the drawer's top edge sits under your
  finger, one pixel per pixel: let go after a short drag up and it finishes opening, otherwise it
  springs back shut. Tapping the dock opens it too, and a swipe that starts on the
  dock itself is left alone, so carrying a dock icon upwards never opens the drawer by mistake. The
  drawer holds
  **tabs you name yourself** and hand-pick apps into, plus an always-present *All apps* tab and
  search. The selector ends with a **+** that names a new tab, and the gear at the right edge of the
  search bar opens Home settings. Drag down on the handle, the search bar, the tabs, an empty tab,
  or the top of the app grid once it has reached the top, and the drawer comes back down with your
  finger; a short drag followed by letting go closes it.
- **Long-press and drag, everywhere.** A home icon lifts under a long press and can be dropped on
  a free cell, on another icon (folding them into a folder) or on a folder (adding to it). Dock
  icons drag the same way: drop one on another icon to fold the two into a dock folder, or in the
  gap between icons to reorder it. Icons and folders cross between the two: drag a dock icon or
  folder up onto the grid and it lands on the cell you release it over (on an app or folder there,
  the two fold into one folder), or drag a desktop icon or folder down onto the dock to move it
  there, or onto a dock icon to fold into it. A long press on an app in the drawer carries it out
  over the desktop: the
  drawer fades, the target cell is highlighted, and releasing there pins the app to that exact
  spot — or, on an app or folder already there, folds the two into a folder in that cell. Pressing
  without moving opens the long-press menu instead, on all three.
- **Desktop pages.** The desktop holds as many pages as you make: long-press empty wallpaper →
  *Add a page*, then swipe left and right between them (the dots above the dock show where you are).
  *Add to home* fills the current page and rolls on to the next page with room, adding one when the
  last is full. A tile's long-press menu has a **Page** row to move it to another page, staying put if
  that page has no free space. The feed opens from the first page only: a rightward drag there pulls
  it in edge-first, one pixel per pixel, and letting go past a short drag finishes the slide;
  everywhere else a horizontal swipe changes pages.
- **A dock you arrange.** Drag a dock icon to reorder it, drop it on another dock icon to fold the
  two into a folder, or carry it up to the desktop; drag a desktop icon onto the dock, long-press
  one to move it left or right, remove it, or open its app info; *Add to dock* in any app's
  long-press menu appends it, up to the dock size in Home settings. A dock slot can be a folder
  too: fold two icons, open the folder with a tap for its contents, rename it, turn on *Cover
  folder* so it shows its first app's icon, and order it left or right from the same menu. The dock
  starts with the usual five and is yours from then on, saved in backups with its folders.
- **Desktop grid → your own shortcuts.** A new install starts with an empty desktop; the grid's
  shape is worked out from the display (see Home settings). Long-press an app in the drawer and
  choose *Add to home*; long-press empty wallpaper to set the wallpaper, add a widget or reopen the
  drawer. Long-press
  a tile to drag it, and drop it on another app or folder to make a folder — keep dragging to
  rearrange, the drop lands where the preview is. While a tile is in the air the grid shows a faint
  outline of its cells and a lit block where the tile will land, and a trash can waits at the bottom
  of the grid: drop an app, folder or widget on it to remove it.
- **Folders, including cover folders.** A folder opens on tap, with *Rename folder* and *Cover
  folder* (the two actions in Loom's folder menu) alongside removing an app or the folder itself.
  Turn cover mode on and the tile becomes just
  its first app's icon — a tap launches that app, a swipe up on the tile opens the contents, and the
  folder closes as you switch it so the new look is visible. Dropping apps on a folder adds them; a
  folder keeps its last app rather than un-grouping itself, and an empty folder disappears.
- **Home settings.** Long-press an empty spot → *Home settings*, or tap the gear at the right of the
  drawer's search bar. Laid out like Loom's, the root is a short list of grouped cards: notification
  dots, *Grid*, *Drawer tabs*, *Feed*, *Gestures*, app names, *Backup & restore*, then rotation and
  the home screen lock. *Grid* opens home columns (3–8) and rows (3–10), dock icons and drawer
  columns, each with a live preview. Before you choose, the grid follows the display the way Loom's
  stock grid does: three to seven columns and three to six rows, a wider grid on a tablet and a
  looser one on a small phone. Changing the grid keeps everything: an item stays where it is while
  it still fits, otherwise it moves to the nearest free cell, and widgets shrink to fit, page by
  page. *Gestures*, *Feed* and *Backup & restore* open the same way, each with a back arrow.
- **Rename and hide apps.** Long-press an app → *Rename* gives it a name of your own in the drawer,
  on home and in search; *Hide from drawer* takes it out of the drawer while it keeps working from
  the home screen and dock. Type **hidden** in the drawer's search to list hidden apps and unhide
  them. An app assigned to a tab is shown only there, not under *All apps*, and swiping left or
  right on the drawer grid moves between tabs.
- **App shortcuts.** Long-pressing an app — in the drawer or on the desktop — lists the shortcuts it
  publishes (dynamic, pinned and manifest ones) above its actions; tapping one runs it in the app's
  own profile. Apps that publish none simply show their actions. The list opens on a held press,
  without waiting for the finger to lift; move the icon first instead and it drags.
- **Notification dots.** A dot on the icon of any app with a notification, on home and in the dock;
  a folder shows a dot when any app inside has one. Like Loom, this needs Android's notification
  access — Vela reads only which packages have a notification, never a word of it — and Home
  settings has the switch and the way to grant it.
- **First run.** When Android does not yet treat Vela as the home app, it asks once, with *Set as
  home* opening the system's home-app picker. Answering either way is remembered.
- **Gestures.** Double-tap an empty spot to turn the screen off, and swipe down on home to open the
  notification shade. Both need Vela's accessibility service — Android lets nothing else do them —
  and Home settings links straight to it. *Lock home screen* stops anything being moved, removed or
  added until you unlock it from an empty spot's menu; it relocks when you leave Vela.
- **Rotation, off by default.** With *Allow home screen rotation* on, home turns with the phone when
  auto-rotate is on.
- **Drag right → feed, off by default.** Loom's feed is opt-in, and so is this one: switch *Feed
  page* on in Home settings and drag right anywhere on home (the very left edge belongs to the
  system Back gesture, so Vela takes the drag from further in). The feed opens as a full-screen
  page with, from top to bottom:
  1. a **widget you choose** (any installed app widget, hosted for real with `AppWidgetHost`). The
     full-screen chooser lists apps alphabetically, each with the widgets it publishes, each preview
     drawn at its own proportion and at a size worth looking at. Drag the handle under it to resize
     it — Loom's 48dp minimum and 70%-of-screen maximum —
     and *Widget above Up next* in Home settings moves it above the card instead of below it. A
     newly chosen widget starts at its own height rather than whatever the last one was set to, and
     the widget is told its size so it lays itself out for it;
  2. an **Up next** card with the system's next alarm and the coming week of calendar events,
  3. the **feed** itself, grouped by day.
  Swipe left anywhere on the feed and the page slides back out under the finger; let go past a
  short drag and it finishes closing, otherwise it springs back open. System Back closes it too.
- **Feed sources.** RSS 2.0, RSS 1.0 (RDF), Atom and **JSON Feed**, each optionally filed under a
  **folder**. Add a feed by its own address or by the address of the site: Vela reads the site's
  `<link rel="alternate">` tags and subscribes to the feed it advertises. A fresh install starts
  with no feeds at all: the built-in sources are only suggestions in the add sheet, and *Restore
  the default sources* brings them in if you want them. The whole list moves in
  and out as **OPML**, folders included.
- **Refresh on a schedule, with a cache.** The last fetch is saved to the app's own storage, so
  the feed is populated the moment it opens and updates in place afterwards. Home settings can
  refresh in the background every hour, 3, 6, 12 or 24 hours (every 3 by default, Loom's default;
  or only when the feed opens), and can
  hold all scheduled refreshes until the phone is on Wi-Fi. Scheduling uses the framework
  `JobScheduler`, so it survives reboots without an extra dependency. *Keep articles* keeps a week,
  30 days (the default), 90 days or a year, dropping anything older from what is stored and shown.
- **Unread, starred, shared, read aloud.** The feed filters to *All*, *Unread* or *Starred*, and a
  **category dropdown** on the same line narrows it to one source folder (or *All feeds*), with the
  unread and starred counts following that category. An
  article opens with a tap, marked read with a dimmed title and an unread dot until then. A long
  press opens its menu: star it, mark it read or unread, **share the link**, **listen** to it through
  the system's default text-to-speech engine, or open the original in the browser. Listen queues the
  text in sentence-sized chunks and leaves the voice alone, so the engine picked in system settings
  reads it; an engine that is missing, rejects the text or never starts says so instead of sitting
  silent.
- **Reader mode.** Opening an article shows its text in Vela rather than the browser: headings,
  paragraphs, quotes and pictures, pulled out of the page and selectable, at the *Reader text size*
  you choose in Home settings — five sizes from Small to Largest. A failed page says so and offers
  the original. *Large images* in Home
  settings shows full-width pictures in the feed list instead of thumbnails.
- **System icon shape.** Icons are cropped with the mask Android is currently using
  (`AdaptiveIconDrawable.getIconMask()`), so the shape chosen in *Wallpaper & style → icon shape*
  applies in the dock and drawer too, including the lettered fallback for apps with no icon.
- **Colourful GrapheneOS icons.** GrapheneOS's own apps — Camera, Apps, PDF Viewer, Info, Auditor and
  Vanadium — and Brave ship a dark or coloured symbol on a white tile. Vela redraws those as the
  same real symbol in white on the app's own colour, the way Loom does, so the home screen reads as
  a set instead of a wall of white squares. An icon is only changed when it genuinely is a symbol
  on a light background (a background sample and an ink-coverage check decide); everything else,
  including the stock Android apps and all other packages, keeps its own icon.

Nothing is copied from another launcher; the code, theme and assets are original to this project.

## Requirements

- Android 15 (API 35) or newer — `minSdk` 35, `targetSdk` 36.
- Material 3 Expressive needs `compileSdk` 37 and AGP 9.1+, so the build uses platform 37 and
  build-tools 37.
- JDK 17 or newer.

## Build

```bash
./gradlew :app:assembleDebug          # debug APK
./gradlew :app:installDebug           # install on a connected device
./gradlew :app:assembleRelease        # minified release (needs your signing config)
```

Then set Vela as the home app: **Settings → Apps → Default apps → Home app → Vela**. The activity
declares `MAIN` + `HOME` + `DEFAULT`, `singleTask`, `stateNotNeeded` and `excludeFromRecents`.

## Permissions

| Permission | Why | When |
| --- | --- | --- |
| `INTERNET` | Fetch RSS/Atom sources | install |
| `READ_CALENDAR` | Fill the *Up next* card | asked when you tap **Connect calendar**; the card works without it |
| `BIND_APPWIDGET` | Host the widget at the top of the feed | granted by the system when you pick a widget |
| `RECEIVE_BOOT_COMPLETED` | Keep a scheduled feed refresh alive across reboots | install |
| Notification access | Which apps have a notification, for the dots | asked from Home settings; package names only |

Launchable apps are read through `LauncherApps` rather than `QUERY_ALL_PACKAGES`, so work-profile
apps show up without a broad package-visibility permission.

## Layout

```
app/src/main/java/app/vela/launcher/
├── MainActivity.kt          HOME entry point, edge-to-edge, HOME-press handling
├── VelaAccessibilityService.kt  lock the screen / open notifications on request
├── VelaNotificationListener.kt  package names with notifications, for the dots
├── Graph.kt                 process-wide service locator
├── data/
│   ├── Models.kt            AppEntry, DrawerTab, DockSlot, HomeItem/HomeFolder, feed and agenda models
│   ├── HomeLayout.kt        per-screen default grid, free-cell search, drop resolution, folders
│   ├── AppRepository.kt     installed apps + icons via LauncherApps, dock defaults
│   └── Prefs.kt             DataStore: tabs, feeds, home items, widget id, display prefs
├── feed/
│   ├── FeedParser.kt        one-pass RSS/Atom/RDF parser (XmlPullParser, no dependencies)
│   ├── FeedStore.kt         concurrent fetch + merge + per-source errors, JSON or XML
│   ├── FeedCache.kt         last fetch on disk, so the feed starts populated
│   ├── FeedRefreshService.kt  JobScheduler refresh, Wi-Fi-only option
│   ├── FeedDiscovery.kt     finds the feed a site advertises
│   ├── Opml.kt              OPML import and export, folders included
│   ├── ReaderExtractor.kt   reader mode: page HTML in, readable blocks out
│   └── AgendaStore.kt       next alarm + calendar instances
├── ui/
│   ├── LauncherScreen.kt    panel state, widget binding, overlays
│   ├── HomeSurface.kt       wallpaper, dock, grid host, empty-state hint
│   ├── HomeGrid.kt          absolute tile layout, long-press drag, folder and smart-folder tiles
│   ├── TileGestures.kt      one gesture for tap, long press and long-press drag
│   ├── HomeSheets.kt        folder contents, tile menu, empty-wallpaper menu
│   ├── SettingsScreen.kt    root list; Grid, Gestures, Feed and Backup pages
│   ├── AppDialogs.kt        the rename-an-app dialog
│   ├── AppDrawer.kt         named tabs with "+", search and settings gear, app grid
│   ├── FeedPanel.kt         widget slot, Up next card, filters, stars, article menu
│   ├── ArticleReaderScreen.kt  read mode: selectable text, pictures, listen
│   ├── WidgetSlot.kt        AppWidgetHostView slot, per-app widget chooser with previews
│   ├── TabEditor.kt         create / rename / delete tabs, assign apps
│   ├── FeedSources.kt       add / remove feeds, folders, OPML
│   ├── Gestures.kt          home gestures: drag right for the feed, swipe up on the desktop for apps
│   ├── Components.kt        page gutter, segmented cards, search pill, connected tabs
│   └── theme/Theme.kt       expressive theme, wallpaper colours, Google Sans Flex
└── util/                    formatting, launching, thumbnails, backup, speech, files, home role,
                             coloured GrapheneOS icons
```

### Shared look

Vela looks like the rest of the family, on purpose. `ui/theme/Theme.kt` mirrors Zino's `ui/Theme.kt`:
Material 3 Expressive through `MaterialExpressiveTheme`, colour taken from the wallpaper
(`dynamicLightColorScheme` / `dynamicDarkColorScheme`, pages and the dock on `surfaceContainer`, cards
on `surfaceBright`, search bars on `surfaceContainerLowest` in light and `surfaceContainerHighest` in
dark, accents only for highlights), and Google Sans Flex for every type style. The shared primitives
live in `ui/Components.kt` and match Zino's `ui/Common.kt` and `ui/Home.kt`:

- a single 16 dp page gutter (`PageGutter`) for search bars, cards and lists
- rows as one card split into segments: 24 dp outer corners, 6 dp inner corners, 2 dp apart
- a circular 56 dp search pill
- a connected selector where the chosen tab grows into a pill in the accent colour
- `LoadingIndicator` for progress, `PullToRefreshBox` on the feed, `MaterialShapes` for icon fallbacks
- `TopAppBar` on every screen opened over the home layer, and a `FloatingActionButton` for a
  screen's main action (add a feed)

The bundled font is licensed under the SIL OFL 1.1: see [NOTICE](NOTICE) and
[licenses/OFL-1.1.txt](licenses/OFL-1.1.txt).

## Notes and limits

- The theme wraps every screen in a root `Surface` carrying `onBackground` as the content colour.
  Material's own theme does not set a content colour, and Compose text with no explicit colour
  falls back to black; that is what made dark mode render dark text on dark pages.
- Feed images use a small in-house loader with an `LruCache`; no image library is pulled in.
- Feeds refresh when the panel opens if the cache is older than five minutes; pull the refresh icon
  to force it.
- Dock and desktop share their drag logic: a carried slot follows the finger as a floating icon,
  the target slot or cell lights up behind it, and letting go moves it — a dock slot above the
  dock lands on the desktop cell, a desktop tile below the grid lands at that place in the dock,
  both in one stored transaction so a shortcut is never in two places or none. Dropping one icon
  on another always folds the two into a folder, whichever side they come from: a dock slot on a
  dock icon (`dockFold`), a dock slot on a desktop app or folder (`moveDockSlotToHome`), or a
  desktop tile on a dock icon (`foldHomeItemIntoDockSlot`), all capped at twelve apps
  (`foldKeysInto`). The gaps around a dock icon are where a slot reorders or inserts instead.
- A shortcut dropped from the drawer onto an occupied desktop cell folds into it the way a desktop
  drag does (`dropAppOnHome`), so a filled grid never refuses an app the drawer offers.
- The dock holds 3–8 slots (default five), each an app or a folder; a folder counts as one slot
  and keeps its cover mode. On first launch it is seeded with phone, browser,
  messages, camera and gallery when they are installed, otherwise the first apps alphabetically;
  that starting set is stored, so removing or reordering icons sticks and shrinking the dock trims
  it from the right. A dock folder is stored as one JSON object beside the plain app keys, so
  backups from earlier versions still restore. Uninstalled apps leave a gap until you remove them.
- The desktop has as many pages as you add (up to seven), each with a configurable grid
  (3–8 × 3–10). The default is worked out once from the display's width and height (see
  `GridConfig.forScreen`), and the drawer gets the same number of columns. Every row takes an equal
  share of the desktop's height, so the grid covers the whole page instead of stopping short. A
  widget takes the cells its provider's minimum size asks for, and is hosted without a card behind
  it; the launcher reports each cell's size back to the provider (`updateAppWidgetSize`), so widgets
  that would draw at their minimum grow to fill. Taps, lists and buttons inside a widget work, and
  pressing and dragging one moves it like an icon. Widgets stay on the page they were added to.
- Home settings applies a grid change immediately, moving the layout onto the new shape, rather than
  waiting for an Apply button: each stepper press is persisted and migrated in one transaction.
- **Backup & restore** writes one `.zip` (a single JSON entry) through the system file picker:
  home layout and folders, pages, dock order, grid size, drawer tabs, feeds, renamed and hidden
  apps, gestures and rotation. Restoring keeps apps that are installed on this phone, leaves out the rest, and drops
  widgets on purpose — Android ties a placed widget to the install that created it — so add those
  again afterwards. The feed's widget slot comes back empty.
- Every feature of Loom has now been ported. Nothing is left on the "not ported" list.
- Widgets render as remote views inside the feed panel, so their own sizing rules apply; the slot
  is least `minHeight`, capped by the panel width.

## License

Apache License 2.0 — see [LICENSE](LICENSE).
