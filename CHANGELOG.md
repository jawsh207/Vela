# Changelog

## Unreleased

- Apps can be dragged from the app drawer into the dock, and into a dock folder. Letting go there did
  nothing before.

## 0.3.6

- Fixed: importing a file that isn't a feed list could crash Vela.
- Lock home screen now covers the dock too, and renaming folders or changing their cover mode.
- Fixed: dropping an app on a full folder lost its icon. The drop is refused now, and Vela says why.
- Fixed: after dragging an icon to a new page, swiping to it could spring back.
- Fixed: opening Rename on an app you had renamed and saving without a change removed your name.
- The Coming up card shows today's all-day events, says which day later events are on, leaves out
  hidden calendars and declined events, and offers to connect the calendar even with an alarm set.
- The feed shows many more pictures, and codes like &#8217; no longer appear in titles and summaries.
  Every feed is fetched whole once after this update, so stories already there are put right too.
- Fixed: a feed added during a refresh wasn't fetched until the next one.
- Home closes everything that is open at once. Pressed again, it goes to the first page.
- Back from drawer tabs or feed sources opened in Home settings returns to Home settings.
- Renamed apps are sorted by their new name in the app drawer.
- Fixed: a drawer tab dragged back to where it had been could jump away again.
- Fixed: an emptied dock said "Loading apps…" for good.
- Uninstalling an app takes its widgets off the home screen, and replacing the feed's widget stops the
  old one from running unseen.
- An app is told when its shortcut is taken off the home screen.
- After a move to a new phone, widgets can be set up again with a tap instead of being unavailable.
- Restoring a backup no longer leaves unseen gaps in the dock for apps that aren't installed.
- Backups, feed lists and long articles no longer hold up the screen, and an article's pictures are
  fetched as you get to them.
- A damaged settings file no longer keeps Vela from opening.
- Restoring a backup asks first, and keeps the apps of a locked Private Space.
- A widget moved to where it doesn't fit goes to the nearest free space, and Vela says so when a drop
  isn't possible.
- Stories are sorted by when they came out, not by when they were last edited.
- With an app in both the personal and the work profile, the notification dot shows only on the one
  that was notified.
- Opening an article stops Listen from the story list, so two voices never talk at once.

## 0.3.5

- Fixed: letting go of a long-pressed widget also tapped it, which opened its app and got in the way
  of resizing it. A slow page swipe that starts on a widget no longer picks the widget up either.
- A widget can be resized as soon as it is added or moved: the frame shows by itself.
- Widgets can be held and dragged out of the widget picker to any spot on any page, or to a new page
  past the last one.
- A home screen page with nothing left on it is removed. "Add a page" is gone from the menu: drag
  something past the last page to make a new one.
- Icons dragged out of the drawer or dock land in the cell under your finger. They could land one
  cell to the right or below.

## 0.3.4

- Home settings has an Open source licences page: what Vela is built with, who made it, and the
  licences in full.
- Fixed: with the feed page turned off, swiping right on the first page could still pull it out a
  little way.

## 0.3.3

- Search in the app drawer finds every app, whichever tab it is in. It only looked in the open tab.
  Names that start with what you type come first, and the keyboard's search key opens the first one.
- Icons, folders and widgets can be dragged from one home screen page to another: hold them at the
  side of the screen until the page turns. It works from the dock, the drawer and folders too.
  Past the last page a new one appears, which stays if you drop something on it.
- Widgets are resized by dragging their edges. The size dialog is gone.
- When an article's web page can't be read, the reader shows the text its feed gives instead of an
  error, with a button for the original page.
- Feeds, articles and pictures with an http:// address, or that are redirected between http and
  https, now load. Before, they failed. When adding a feed, https:// can be left out.
- Listen can pause and carry on from the same paragraph, and the article scrolls along with it.
- Feeds can be renamed: tap one in Feed sources.
- A Back to top button appears when you scroll back up in the feed or an article.

## 0.3.2

- The app drawer's tabs are centred, as in Loom. When there are more than fit they scroll as before.
- The app drawer and the feed have rounded corners on the edge facing the home screen, as round as
  the phone's own dialogs, and the home screen fades out behind them, as in Loom.
- An open article stays inside the feed's rounded panel, and swiping left on it closes the feed.
- Status bar icons turn dark or light to suit the app drawer, the feed and Vela's settings when one
  of them is open. They followed the wallpaper even then, and could be hard to read.
- Fixed: with a live wallpaper that doesn't tell Android its colours, status bar icons were dark in
  dark mode and light in light mode, the wrong way round.

## 0.3.1

- Refreshing the feed is much quicker. Stories appear as each website answers instead of waiting
  for the slowest one, websites are asked only for what changed since last time, and restarting the
  launcher no longer fetches everything again.
- Fixed: the feed could stay on its loading spinner, and never refresh again until Vela restarted,
  after Android stopped a background refresh partway.
- App icons are the same size as in Loom on the same phone and grid, on the home screen, in the
  dock, folders and the app drawer. They were noticeably smaller. On grids with many rows they
  shrink to leave room for their names.
- The dock has the same space at its sides as the home screen: its first and last icons line up with
  the outer columns above, and the others are spread evenly between them.

## 0.3.0

- While you drag anything, a bar across the top offers Remove and Uninstall, as in Loom. It
  replaces the trash can. Uninstall shows for apps that aren't built into the system, and Android
  asks before uninstalling.
- Dock icons slide aside while you drag one, to show where it will land. Hold it on another
  icon's middle to make a folder.
- An open folder is only as wide as its apps need, and a folder icon centres two or three apps.
- Each drawer tab ends with an Add apps tile for choosing its apps.
- Drawer tabs can be put in order in Home settings › Drawer tabs: drag a tab by its handle.
- In the article reader, Share is now in the ⋮ menu.
- Uninstalling an app now removes its icons from the home screen, the dock and folders, with its
  pinned shortcuts. They used to stay behind as "Unavailable app" and did nothing when tapped.
- Apps inside an open folder can be dragged to a new place: hold an app, then move it. The other
  apps slide aside as it passes. Dragging it past the folder's edge drops it on the home screen.
  This works for folders on the home screen and in the dock.

## 0.2.7

- Opening Vela from an app list while it isn't the home app now asks to make it the home app
  every time, the way Loom does, instead of a one-time prompt inside Vela. When Vela already is
  the home app, its icon opens Vela's settings.

## 0.2.6

- The "Set as home" button in the prompt after installing works again. It opened Android's
  dialog in a way that closed it at once. When Android won't show the dialog any more, the
  button opens Settings' Default apps page instead, as Loom does.

## 0.2.5

- If icon shapes picked in Wallpaper & style don't apply after switching launchers, force-stop
  Wallpaper & style and open it again. The README and guide now say so.

- Vela now needs Android 16 or 17, the same versions Loom supports. Android 15 is no longer
  supported.

## 0.2.4

- Icon shapes picked in Wallpaper & style now change Vela's icons. Vela told the picker which
  shape and grid were current in a form it didn't read, so the picker found none and never applied
  a pick.

## 0.2.3

- Icon shapes picked in Wallpaper & style now reach Vela. The picker sends the shape and the grid
  together, and Vela was turning that down. The picker's grid choices now work with Vela too.
- Swiping the app drawer closed follows the finger again. It used to move at about half speed,
  stall part way, or spring back open.

## 0.2.2

- Icon shapes now really follow Wallpaper & style, the way Loom's do, and change as soon as a new
  shape is picked.
- A long-press menu stays where it opened and closes at the first touch outside it, instead of
  moving to that touch.
- Long-pressing gives a small buzz, as in other launchers.
- Swiping between home screen pages follows the finger and settles smoothly; before, pages flipped
  with no animation.
- A quick flick now opens or closes the drawer and the feed, or turns the page, even when short,
  and the slide carries on at the finger's speed.
- Icons glide into place when dropped, instead of jumping back for a moment first.
- Dragging icons, opening the drawer and sliding the feed no longer redraw the whole home screen
  on every frame, so they run more smoothly.
- Dock icons are exactly the home screen's size.
- Feed pictures fade in without pushing the text around, and are loaded at screen size, using far
  less memory; very large downloads are skipped.
- Pressing Home closes the small dialogs a menu opens.

## 0.2.1

- Icons now take the shape picked in Wallpaper & style, everywhere: home screen, dock, drawer,
  folders and shortcuts. Its App names switch works with Vela too.
- Long-pressing any icon opens a small menu right beside it with the app's own shortcuts first
  (New message, New note), including in the dock and inside folders, where they were missing.
- Folders open as a card of their apps, with a ⋮ menu to rename, make a cover folder or remove.
- The dock is classic: icons on the wallpaper at home screen size, no white bar.
- Folder icons are round or rounded-square to go with the icon shape, and the darkening over the
  wallpaper is lighter.

## 0.2.0

### Home screen
- Changing the grid no longer stacks icons on top of each other: anything that doesn't fit moves
  to the nearest free spot, another page with room, or a new page.
- Making the dock smaller moves the icons that no longer fit to the home screen instead of
  removing them.
- "Lock home screen" now stays on. Unlocking from an empty spot's menu lasts until you leave the
  home screen.
- Widgets can be made wider, narrower, taller or shorter from their menu.
- Widgets with their own setup screen (weather, notes) now open it before they're placed.
- Other apps' "Add to home screen" (web pages, contacts, chats) now works.
- New: "Add new apps to home screen" in Home settings.
- Apps now open by growing out of the icon you touched.

### Work profile and Private Space
- Work apps no longer disappear when the same app is also installed personally; work apps carry
  a briefcase badge.
- A switch at the end of All apps pauses or resumes work apps; paused apps look switched off.
- Private Space has its own section at the end of All apps, which can be locked and unlocked
  there.
- App info from a work app's menu opens that copy's page.

### Drawer
- Apps stay in their drawer tab after an update.

### Feed
- Stories are kept for the time you chose, even after a website stops listing them. Starred
  stories stay until you unstar them.
- The Coming up card (previously "Up next") updates as soon as an event or alarm changes.
- The background refresh no longer starts its wait over every time the launcher restarts.

### Backup
- Backups now include widgets (they come back as placeholders you tap once to set up) and the
  "Add new apps" and lock settings.

### Look
- Home settings, menus, folders, drawer tabs and feed sources now use the same grouped cards,
  headings, top bar and press bounce as Calendar, Contacts, Dialtone and Notes.
- Icons are drawn sharp on high-resolution screens.
- All text can now be translated, and every button has a spoken label.

## 0.1.0

First release.
