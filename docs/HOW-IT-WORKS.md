# How Vela works

A plain-language guide to what Vela does and where each part lives, for anyone who wants to
understand the app without reading code. For building and installing, see the
[README](../README.md); for the rules every change follows, see [CONTRIBUTING](../CONTRIBUTING.md).

## What Vela is

Vela is a home screen app ("launcher") for Android 16 and 17, the versions Loom supports. It is
written from scratch rather than built on another launcher, and does what Loom does: pages of apps,
folders and widgets, a dock, an app drawer with tabs, a feed panel, and Loom's extras on top. It
shares a few pieces with Loom, mostly the article reader and the colourful icons, and takes its icon
shapes and table of icon sizes from Android's own launcher; `NOTICE` credits what comes from others. Its
screens look like the owner's other apps (Calendar, Contacts, Dialtone, Notes): the same colours, grouped cards,
headings and search bar.

## What's on the screen

### Home screen and dock
Pages of app icons, folders, widgets and pinned shortcuts over the wallpaper, with the dock along
the bottom.

- **Moving things.** Touch and hold an icon to pick it up. Drop it on a free spot, or on another
  icon to make a folder. Icons move between the home screen and the dock the same way, and an app
  dragged out of the drawer can be dropped on either, or into a folder there. In the
  dock, the other icons slide aside after a moment's pause to show where it will land; holding it
  on an icon's middle lights that icon up for a folder instead.
- **Remove and Uninstall.** While anything is being dragged, a bar across the top of the screen
  shows *Remove* and *Uninstall*, as in Loom. *Remove* takes it off the home screen, out of the
  dock or out of its folder; *Uninstall* opens Android's own prompt for the app, and its icons go
  if it is uninstalled. An app built into the system shows no *Uninstall*, and an app dragged from
  the drawer shows only *Uninstall*, since it isn't anywhere to be removed from.
- **Long-press menus.** Holding an icon opens a small menu beside it, as in a classic launcher:
  first the app's own shortcuts (such as *New message* or *New note*), then what can be done with
  it. This works the same on the home screen, in the dock, in the drawer and inside folders.
  The phone gives a small buzz as the menu opens. To drag an icon instead, move the finger as soon
  as it has been held, before the menu opens; a widget, or an app inside a folder, can still be
  dragged after that, which closes the menu. When an app has more shortcuts than fit, they scroll
  and the actions below them stay in view. A touch anywhere outside the menu closes it.
- **Folders.** A folder opens as a card of its apps over the home screen, with its name at the top,
  only as wide as its apps need: one column for one app, two for up to four, three for up to nine
  and four beyond. On the home screen its icon centres two or three apps rather than leaving a
  gap. The card has a ⋮ menu to rename the folder, make it a cover folder or remove it. Holding an
  app inside offers *Remove from folder*. Moving on from that long press picks the app up: the menu
  closes, the other apps slide aside as it passes, and letting go keeps the new order (the first
  app is a cover folder's cover). Dragged past the card's edge, the folder fades and the app can be
  dropped on the home screen like one from the drawer, or on the bar at the top; it leaves the
  folder only if it lands. A locked home screen
  keeps folders as they are. A cover folder shows its first app's icon instead of a little grid: a
  tap opens that app and a swipe up opens the folder.
- **Uninstalled apps.** When Android reports an app removed, its icons, widgets, pinned shortcuts and places
  in folders go from the home screen and the dock; a folder left empty goes too. An update doesn't
  count as a removal, and apps that are only unavailable for a while (a paused work profile, a
  locked Private Space) keep their places.
- **Removed profiles.** When a work profile or Private Space is deleted from the phone, its icons and
  pinned shortcuts go the same way, also if that happened while Vela wasn't running.
- **Dock.** Its icons sit on the wallpaper at the home screen's size, with no bar behind them. The
  first and last line up with the home screen's outer columns and the others are spread evenly
  between them; a dock too full for that uses some of the space at its sides.
- **Moving between pages.** Held at the side of the screen, anything being dragged turns the page
  after half a second, and can be dropped on the new one. Past the last page a new page appears,
  up to seven, and goes again if nothing is dropped on it.
- **The Home button** closes whatever is open. Pressed again, with nothing open, it goes to the first
  page.
- **Empty pages.** A page goes as soon as the last thing on it does, and the pages after it move up.
  A home screen with nothing on it keeps one.
- **Widgets.** In the widget picker, tap a widget to put it in the first free space of the page
  shown, or hold it and drag it out: the picker fades away, the space it will take lights up (the
  nearest free one), and the sides of the screen turn the page. A widget takes as many cells as it
  asks for, or as its size needs. A widget just added or moved has a frame around it whose sides can be dragged, as far
  as there is room; *Resize widget* in its menu brings the frame back, and a tap anywhere else ends
  it. Widgets that have their own setup screen (a weather place, a notes widget's
  note) open it first, and backing out of it leaves the widget out. Widgets are brought up to date
  each time the home screen comes back into view, and drawn afresh when dark mode or the display
  size changes. One that can't be shown for now is tried again by itself. A swipe up or down on a list
  in a widget scrolls the list, unless all of it is already in view; stacks of pictures or cards
  turn every 20 seconds while they can be seen.
- **Shortcuts from other apps.** When a browser, Contacts or a chat app offers *Add to home
  screen*, Vela asks once and puts the shortcut where there's room. Taking it off the home screen
  tells the app it is gone.
- **Lock home screen.** Stops anything on the home screen and dock from being moved, removed or
  added. Apps still open and their menus still work. Touching and holding an empty spot offers to
  unlock it until you leave the home screen or turn the screen off. The lock itself stays on until
  it's switched off in Home settings.
- **Gestures.** Double-tap an empty spot to turn the screen off, and swipe down to open the
  notifications. Both need Vela's accessibility service, because Android only lets accessibility
  services do these.
- **Rotation.** Off by default on phones; tablets always turn.
- **Becoming the home app.** Vela's icon in app lists is a small see-through screen, not the home
  screen itself, as in Loom. Opened while Vela isn't the home app, it shows Android's own dialog
  for choosing one, every time. Android only shows that dialog to an app that waits for the
  answer, and stops showing it after it has been turned down a few times; then Settings' Default
  apps page opens instead. Opened while Vela is the home app, it shows Vela's settings.

### The app drawer
Every app, opened by swiping up. It's a sheet with rounded top corners, below the status bar, and
the home screen fades out behind it. The corners are as round as the phone's own dialogs, like
Loom's.

- **Drawer tabs.** Your own tabs (say, "Bank" or "Games"), each holding the apps you choose. They
  sit centred, or scroll sideways when there are more than fit. Swipe left and right between them; the row follows. An app in a tab shows only there, not under *All apps*. Each tab
  ends with an **Add apps** tile that opens its list of apps to tick; backing out returns to the
  drawer. In Home settings › Drawer tabs, a tab is dragged by its handle to change the order (with
  *Move up* and *Move down* for TalkBack). Tabs remember the app, not one of its screens, so an
  app stays in its tab after an update.
- **Search** looks through every app, whichever tab it is in, and puts names that start with what
  you typed first. The keyboard's search key opens the first one.
- **Rename and hide apps.** Touch and hold an app to give it a name of your own, or to hide it.
  Typing **hidden** in the search lists hidden apps so you can bring them back.
- **Work apps.** They sit with the rest, marked with a briefcase. An app installed both personally
  and for work shows twice, and each copy keeps its own place and name. A switch at the end of
  *All apps* pauses work apps.
- **Private Space.** It has its own row at the end of *All apps*. Unlocking it (with the phone's
  own lock screen) lists its apps under that row. Its apps are never put in tabs, search results
  or on the home screen automatically.

### Icons
- **Size.** Icons are as big as Loom's on the same phone and grid: a size that suits the screen,
  smaller when there are more columns or dock icons than fit. The dock and folders use the home
  screen's size. With many rows, home screen icons shrink further to leave room for their names.
- **Colourful GrapheneOS icons.** GrapheneOS's own apps have a dark symbol on white. Vela turns
  them around: the symbol in white on a colour of its own.
- **Icon shape** follows the shape chosen in the system's Wallpaper & style, everywhere in Vela,
  the same way Loom does. The picker applies its choice to Android itself; Vela reads it through
  its own copy of the system's resources (the only copy that shows the choice) and redraws every
  icon as soon as Android says it changed, or when you come back to the home screen. Newer
  versions of the picker (GrapheneOS's among them) instead ask the home app which shapes and
  grids it offers and send it the pick; Vela answers those too. A grid picked there changes Vela's
  grid exactly as Home settings would, and the picker's *App names* switch is the same as Vela's
  own. The picker's preview of the home screen stays empty for Vela. Folder
  backgrounds are round with round shapes and rounded squares with squarer ones. Wallpaper & style
  looks up the home app once and keeps sending to it until the picker's process ends, so after a
  change of home app its picks can go to the old launcher; force-stopping Wallpaper & style
  (Settings → Apps) fixes that. Vela can't change this from its side.
- **Colours** come from the system and the wallpaper, light or dark with the system theme.
- **Status bar icons** are coloured as in Loom. Over the home screen they are dark when Android says
  the wallpaper suits dark text, and white otherwise, whatever the system theme. Over the open
  drawer, the feed and Vela's own pages they follow the light or dark theme.

### The feed panel
Off by default. When it's on, dragging right from the first home screen page opens a panel for
reading websites' RSS, Atom and JSON feeds. Its right-hand corners are rounded and the home screen
fades out behind it, like the app drawer.

- You add a feed (or just a website's address, and Vela finds its feed), rename feeds, sort them
  into folders, and import or export them as an OPML file.
- Opening a story shows it inside the same panel, with the list kept in place behind it. It is just
  the article, pulled out of the web page the way Firefox's Reader View does. Its text can be
  selected and copied.
- If the page can't be read, the story shows the text its feed gives instead, and says so.
- **Listen** reads an article aloud with the phone's text-to-speech engine, scrolling along; it can
  be paused and picks up at the same paragraph. Music pauses while it reads. When a call or another
  app takes over the sound, reading pauses, and goes on by itself if that was only for a while.
- Redirects are followed, including from http to https. Plain, unencrypted http works too, for sites
  that have nothing else.
- A **Back to top** button shows when scrolling back up in the list or an article.
- Stories can be starred, shared, marked read, and filtered to unread or starred.
- Stories stay for the time you choose (a week to a year), even after their website stops listing
  them. Starred stories stay until you unstar them.
- **At the top** can sit a widget of your choice and a **Coming up** card: your next alarm and the
  coming week's calendar events with the day of any that aren't today, brought up to date as the
  feed opens and whenever they change while it is open. Hidden calendars and events you declined are left out. Calendar access is asked for
  from the card; without it the card shows just the alarm.
- Vela checks for new stories in the background, from every hour to once a day (or only when the
  feed opens), optionally only on Wi-Fi, and never while the battery is low. This is the only part of Vela that uses the internet.
- A refresh shows each website's stories as they arrive. It skips websites checked in the last five
  minutes unless you refresh by hand, and asks the rest only for what changed since last time. Those that couldn't be reached are named, with
  what went wrong, at the end of the list.

## Settings

Everything is in **Home settings** (touch and hold an empty spot, or the gear in the drawer):

| Setting | What it does |
|---|---|
| Notification dots | A dot on apps with a notification (needs notification access) |
| Grid | Home screen columns and rows, dock size, app drawer columns (columns and rows can also be picked in Wallpaper & style) |
| App names on home | Show or hide the names under home screen icons |
| Add new apps to home screen | A newly installed app gets an icon where there's room |
| Drawer tabs | Create, rename, fill, reorder and remove drawer tabs |
| Feed | Turn the feed on, story style and text size, the widget's place, refreshing, how long stories are kept, feed sources |
| Gestures | Double-tap to lock, swipe down for notifications |
| Allow home screen rotation | Let the home screen turn with the phone |
| Lock home screen | Stop the home screen and dock from being changed |
| Backup & restore | Save your setup to a file, or bring one back |
| Open source licences | The libraries, font and other work Vela is built with, and their licences |

### Changing the grid size
Nothing is removed. Each item stays in its spot if it still fits; if not, it goes to the nearest
free spot on the same page, then to any page with room, then to a new page at the end. Dock icons
that don't fit a smaller dock move to the home screen the same way, and a widget bigger than the
new grid shrinks to fit.

### Backup & restore
A backup is one `.zip` file saved wherever you choose. It holds the home screen and dock (pages,
folders, widgets, pinned shortcuts), every setting, drawer tabs, renamed and hidden apps, and
your feeds with the starred stories and which ones were read. Restoring asks first, since it replaces what is there.
Apps that aren't installed are left out, but not those of a locked Private Space. Widgets
come back as placeholders you tap once to set up, because Android ties each placed widget to the
installation that placed it. The same goes when Android itself moves Vela to a new phone.

If Vela's settings file is ever damaged beyond reading, it starts over empty instead of failing each
time it opens. A backup brings everything back. If only the list of what is on the home screen is
damaged, Vela keeps what it can still read of it and puts the damaged copy aside in the same file.

## Where things are kept

Everything stays on the phone, in Vela's private storage; nothing is sent anywhere.

- **The layout and settings** (pages, dock, folders, widgets, grid, tabs, names, hidden apps,
  feeds, switches) are in one settings file.
- **Read and starred marks** are in a settings file of their own, so marking a story read doesn't
  rewrite the layout.
- **Drawn app icons** are kept in Vela's cache, so they show at once when it starts; Android may clear
  it, and then they are drawn again. Icons of Private Space apps are never kept.
- **Pictures from feeds and articles** are in the same cache, up to 40 MB, for as long as their website
  allows.
- **Saved stories** are in a file of their own, replaced in one step so a crash can't leave half
  of it.

## Which file does what

All of these are in `app/src/main/java/app/vela/launcher/`.

| Part | File |
|---|---|
| The home activity, bar colours, widget setup results | `MainActivity.kt` |
| "Add to home screen" from other apps | `PinShortcutActivity.kt` |
| Double-tap to lock, swipe down for notifications | `VelaAccessibilityService.kt`, `ui/Gestures.kt` |
| Notification dots | `VelaNotificationListener.kt`, `data/NotifiedApps.kt` |
| What lives as long as the app (settings, apps, feed) | `Graph.kt` |
| The home screen's state and every change it makes | `ui/LauncherViewModel.kt` |
| Arranging the home screen, feed, drawer and menus | `ui/LauncherScreen.kt` |
| Pages, page dots and dock | `ui/HomeSurface.kt` |
| One page's grid: tiles, dragging, dropping, folding | `ui/HomeGrid.kt`, `ui/TileGestures.kt` |
| Where things go on the grid, grid changes, folders | `data/HomeLayout.kt` |
| Long-press menus, the open folder, page and size dialogs, widget placeholders | `ui/HomeMenus.kt`, `ui/Popups.kt` |
| Dragging apps inside an open folder and out of it | `ui/FolderGrid.kt` |
| The Remove / Uninstall bar shown while dragging | `ui/DropBar.kt` |
| Naming dialogs (apps, folders, tabs) | `ui/AppDialogs.kt` |
| Rounded corners and backdrop of the drawer and feed | `ui/Sheets.kt` |
| Carrying a tile to another page, turning pages at the edge | `ui/TileCarry.kt` |
| Resizing widgets by their edges | `ui/WidgetResize.kt` |
| App search | `data/AppSearch.kt` |
| Back to top button | `ui/BackToTop.kt` |
| Opening web addresses, following redirects | `util/Http.kt` |
| The app drawer, work and Private Space rows | `ui/AppDrawer.kt`, `ui/DrawerSlide.kt` |
| Drawer tabs screen | `ui/TabEditor.kt` |
| Installed apps, profiles, app shortcuts | `data/AppRepository.kt` |
| Starting apps and shortcuts, App info | `util/Launch.kt` |
| Placing widgets (permission, setup, placement) | `ui/WidgetBinder.kt`, `ui/PendingWidget.kt` |
| Widgets on the home screen and in the feed, widget picker | `ui/WidgetSlot.kt` |
| Keeping widgets up to date, turning stacks, lists in widgets | `ui/WidgetHost.kt` |
| How many cells a new widget takes | `data/WidgetSizing.kt` |
| Home settings | `ui/SettingsScreen.kt` |
| Credits and licences in Home settings | `util/Licences.kt`; the texts are `NOTICE`, `LICENSE` and `licenses/` |
| Saved layout and settings, backups | `data/Prefs.kt`, `data/LauncherState.kt`, `util/BackupArchive.kt` |
| Data types | `data/Models.kt` |
| Colourful GrapheneOS icons | `util/ColoredIcons.kt` |
| Icon sizes | `data/IconSizing.kt`, `ui/IconSizes.kt` |
| Keeping drawn icons on the phone | `util/IconFiles.kt` |
| Icon shapes, drawing icons in them | `ui/IconShape.kt`, `util/IconRenderer.kt` |
| Answering Wallpaper & style (icon shape, app names) | `LauncherCustomizationProvider.kt` |
| The family look: theme, cards, headings, top bar, search bar | `ui/theme/Theme.kt`, `ui/Components.kt` |
| Messages shown in the phone's language | `ui/UiText.kt`, `res/values/strings.xml` |
| Asking to be the home app (Vela's icon in app lists) | `SetDefaultHomeActivity.kt`, `util/HomeRole.kt` |
| Feed panel | `ui/FeedPanel.kt` |
| Feed sources screen, OPML | `ui/FeedSources.kt`, `feed/Opml.kt`, `util/TextFiles.kt` |
| Fetching and keeping stories | `feed/FeedStore.kt`, `feed/FeedParser.kt`, `feed/FeedDiscovery.kt`, `feed/FeedCache.kt` |
| The day headings between stories | `feed/FeedDays.kt` |
| Read and starred marks | `feed/FeedMarks.kt` |
| Background refresh | `feed/FeedRefreshService.kt` |
| Article reader | `ui/ArticleReaderScreen.kt`, `feed/ReaderExtractor.kt`, `feed/ReaderBlocks.kt`, `util/RemoteImages.kt` |
| Reading aloud | `util/Speaker.kt` |
| Coming up card | `feed/AgendaStore.kt`, `data/ComingUp.kt` |
| Times and dates | `util/Formatters.kt` |

## How it's tested

Every push is built on GitHub, every file is checked for a description, and unit tests check the
rules that don't need a phone: grid changes keep every item and never stack two in one spot, dock
icons land on the home screen, drops make folders the right way, new widgets get the right number of
cells, a damaged layout is read as far as it goes, tabs remember apps, icons get Loom's sizes, and the feed keeps and drops the right stories and never gets stuck refreshing.
Widgets, pinned shortcuts, work profiles, Private Space,
gestures and the look can only be checked on a phone.

## Publishing on Zapstore

Releases also go to Zapstore, the Nostr app store, by hand from the Actions tab.
`zapstore.yaml` is the store listing. `.github/workflows/zapstore-publish.yml` builds Zapstore's
publishing tool with one added file, `.github/zapstore/ci_proof_signer.go`, which signs the app's
claim with the release key from the repository's secrets, and publishes the newest release
signed through a bunker (the `SIGN_WITH` secret). `.github/workflows/zapstore-claim.yml` signs
a claim message from zapstore.dev on its own. `.github/zapstore/zsp-signer.patch` changes how
the tool reaches the signer: it no longer waits for every relay in the link, so one that is down
can't stop the request, and the log says which relays took it. See the README's Zapstore section.

The store pictures are taken by the Screenshots workflow (`.github/workflows/screenshots.yml`),
run by hand: it walks through the app on an emulator (`scripts/screenshots.py`, on an Android image
with no Google apps, with a made-up feed from `scripts/screenshots-feed/`) and pushes the pictures to
the `screenshots` branch. Those in `fastlane/metadata/android/en-US/images/`, used by the README and
the Zapstore listing, can come from there or from a phone.
