# Contributing

See [README.md](README.md) for building and installing, and [docs/HOW-IT-WORKS.md](docs/HOW-IT-WORKS.md)
for what each part does.

## Commits

Commit as the repo owner, `jawsh207 <76641448+jawsh207@users.noreply.github.com>`, with no
co-author trailers or session links. Don't credit any tools or services in files, commit messages,
release notes or pull requests. A commit message is a short summary line, then a few lines on what
changed and why when it isn't obvious.

## Code

- Kotlin and Jetpack Compose, Material 3 Expressive (material3 1.5). Android 16 (API 36) and 17 only, the same as Loom.
- Written from scratch, not a fork: no launcher code from Launcher3 or any other launcher. The only
  things from Launcher3 are two pieces of data, the icon shape outlines and the table of icon sizes;
  don't add more without crediting them in `NOTICE`. Loom is the reference for what Vela does.
- Code from the owner's other apps (Calendar, Contacts, Dialtone, Notes; Apache 2.0) can be reused
  freely, and so can the parts of Loom that were written for Loom (its `folio` package). The rest of
  Loom is Launcher3.
- Credit every library that ends up in the app in `NOTICE`, including those that others bring along.
  Home settings shows that file and the licences, so a new licence also goes in `licenses/`, in
  `bundleLicences` in `app/build.gradle.kts` and in `util/Licences.kt`.
- Keep the look in step with Calendar, Contacts, Dialtone and Notes: the theme in
  `ui/theme/Theme.kt`, grouped cards (`ListRow`, `segmentShape`, `GroupedRows`), section headings
  (`SectionHeader`), the top bar (`BackTopBar`), the search bar and the press bounce in
  `ui/Components.kt` match theirs. Pages are on `surfaceContainer`, cards on `surfaceBright`.
- State and changes belong in `LauncherViewModel`; composables show state and pass on what the
  person did. Rules that don't need a phone (where things go on the grid, what a drop does, what
  the feed keeps) are plain functions outside the screens, so they can be tested.
- Every saved change is one DataStore transaction (`Prefs.edit`), so two quick changes can't lose
  each other. Never drop part of someone's layout: anything that no longer fits moves somewhere
  that does.
- App keys are stored everywhere (desktop, dock, names, hidden apps); never change the format of
  an existing key, or people's layouts stop matching their apps. Drawer tabs store tab keys
  (package and profile), so an app stays in its tab across updates.
- Private Space apps stay in their own section of the drawer: never in tabs, search, the hidden
  list or automatic placement on the home screen.
- All text people see or hear is a string resource in `res/values/strings.xml`, including
  content descriptions and toasts. Nothing in English is hard-coded.

## Documentation

Describing the code is part of every change, not a follow-up:

- Every Kotlin file, and every class, object, interface and function in it that isn't private,
  starts with a `/** … */` description: in plain words, what it is and why it's there, plus
  anything surprising (an Android rule it works around, why it runs where it does).
- When you change code, re-read its description and fix anything the change made wrong.
- Comments inside functions explain why, not what. Describe only what the code does; check each
  claim against the code.
- Update `README.md` when a change affects building, installing, permissions or how a feature
  behaves.
- Update `docs/HOW-IT-WORKS.md` in the same commit when a change adds, removes, renames or moves a
  feature, screen, setting, permission or file. It's for people who don't read code: keep it free
  of code and keep its tables accurate.
- Add a plain-language line to `CHANGELOG.md` under `## Unreleased` for every change people will
  notice.

`python3 scripts/check-docs.py` lists anything missing a description. CI runs it on every build and
stops the build if something is missing.

## Tests

Unit tests live in `app/src/test` and cover the grid migration, drops and folders, drawer tab
keys, how the feed keeps articles and where a long-press menu goes. Add or update tests with any
change to that logic. Run them with `./gradlew :app:testDebugUnitTest`; CI runs them on every push.

Some things can only be checked on a phone: widgets and their setup screens, pinned shortcuts,
work profiles and Private Space, gestures, and how the screens look. Say plainly what a change
hasn't been tried on.

## Releases

Push a tag such as `v0.2.0`, or run **Build Release** by hand on `main` with the new tag name
(`gh workflow run build-release.yml --ref main -f tag=v0.2.0`), which creates the tag.
**Build Release** (`.github/workflows/build-release.yml`) builds the signed APK and publishes it,
with that version's section of `CHANGELOG.md` as the release notes. Before releasing, move the
`## Unreleased` lines in `CHANGELOG.md` under the new version, and raise `versionCode` and
`versionName` in `app/build.gradle.kts`. Never generate a new signing key or change signing.
