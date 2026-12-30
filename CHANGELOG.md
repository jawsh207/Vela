# Changelog

## Unreleased

## 0.3.11

- The app drawer opens more smoothly: it is ready before you swipe up instead of being put together
  as you do.
- App icons are there sooner after Vela starts. They are kept on the phone instead of being drawn
  again each time; those of Private Space apps are not kept.
- Notification dots, the lock and swipe-down gestures and the Coming up card do much less work in the
  background.
- Background feed updates wait while the battery is low. Opening the feed still fetches it.
- Small pictures in the feed take far less memory.
- Feed pictures are kept on the phone for as long as their website allows, instead of being downloaded
  again after every restart.
- The home screen redraws less, and widgets that turn their pictures rest while something covers them.
- *Only when the feed opens* and *Only on Wi-Fi* now also hold when Vela starts, which fetched the feeds
  whatever was chosen.
- Backups hold the starred stories themselves, not only which ones were starred.
- Very long feeds load, and a mistake somewhere in a feed no longer costs the stories before it.
- Screen readers can open icons and their menus on the home screen, in the dock and in the drawer.
- Dragging works in languages written from right to left.
- Deleting a drawer tab or removing a feed asks first.
- Saving over an existing backup or feed list leaves nothing of the old file behind.
- What was searched for in one drawer tab's list of apps no longer carries over to the next.
- Stories of the last feed you removed no longer come back after a restart.
- Status bar icons can be read over the widget picker.
- Widgets are told their full size; it was a little less than they had.
- A widget isn't lost when Android restarts Vela while the widget's setup screen is open.
- A widget is added after you answer yes to Android's question whether Vela may show it. Vela took that
  answer for a no.
- A widget left over from being added when Vela was stopped no longer goes on being updated unseen.
- *Coming up* follows calendar changes from the moment calendar access is given, not only after Vela
  restarts.
- Long lists in small windows, such as your tabs and the pages to move to, scroll.
- When a work profile is removed, its icons go from the home screen and the dock.
- Listening to an article pauses music, and pauses for calls.
- A feed left open past midnight no longer calls yesterday's stories *Today*.
- Feeds that didn't load are named, with what went wrong.
- The row of drawer tabs follows as you swipe between tabs.
- Stories whose website gives no real date can no longer stop the feed.

## 0.3.10

- Widgets no longer stop updating until Vela is restarted. Android stops sending updates to a home app
  after one can't be delivered, and Vela now asks for them again, with whatever was missed, each time
  the home screen comes back into view, as Loom does.
- Widgets take on the new look when dark mode or the display size changes.
- Widgets that turn their pictures or cards by themselves do so now, every 20 seconds as in Loom.
- A widget that couldn't be shown, because its app was being updated for example, comes back by itself.
- A swipe up or down on a list in a widget is always the list's, never the drawer's or notifications'.
- New widgets take the space they ask for. They were made far too big, as was the feed's widget to
  begin with. Widgets already placed keep their size; long-press one and choose *Resize widget*.
- The widget picker shows the preview pictures of more widgets.
- Too much widget content arriving at once can no longer crash the home screen.
- A story with an address Android refuses to open no longer crashes the home screen.
- Pushing the drawer back down with the same finger no longer opens notifications.
- Two feeds that number their stories the same way no longer hide each other's.
- If the saved home screen is ever damaged, what can still be read of it is kept.

## 0.3.9

- Status bar icons over the home screen are now coloured the way Loom does it: dark when Android says
  the wallpaper suits dark text, and white on every other wallpaper. Some wallpapers got dark icons
  in Vela and white ones in Loom.

## 0.3.8

- Long-press menus open reliably. A finger that trembled a little while holding an icon could keep the
  menu from opening, or start dragging the app instead.
- App info, Rename and the other actions are always in view in an app's long-press menu. With many
  shortcuts, only the shortcuts scroll, and the menu keeps clear of the navigation bar and keyboard.
- The menu no longer changes size just after it opens, which could move an action as you tapped it.
- Moving the finger after a menu opens in the app drawer no longer scrolls or closes the drawer.

## 0.3.7

- Apps can be dragged from the app drawer into the dock, and into a dock folder. Letting go there did
  nothing before.
