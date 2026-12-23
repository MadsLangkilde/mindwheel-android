# CLAUDE.md

MindWheel for Android: the phone companion to MindWheel on the Mac (Kotlin, Jetpack Compose, Material 3). The Mac is
the server; the contract is `docs/remote-api.md` in the MindWheel repo (github.com/MadsLangkilde/mindwheel-macos; locally `~/projects/claude_plugins/kb`). Protocol changes go
there first and must keep the iOS app (`~/projects/mindwheel-ios`) working too. Each app keeps its own logic.

## Build and test

- `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`, then `./gradlew assembleDebug testDebugUnitTest`.
- Deploy to a connected phone: `./gradlew installDebug`.
- Published to github.com/MadsLangkilde/mindwheel-android only as a cleaned copy (the same rules as the MindWheel repo);
  never add it as this repo's remote or push from here. Commit only when asked. Never write test data to `~/knowledgebase` or the user's repos.

## Rules

- No API keys on the phone; the device token stays encrypted with an Android Keystore key.
- Nothing is cut off or squeezed at any width. Chip and button rows wrap whole, never scroll sideways. Lists and
  empty states are top-aligned.
- Messages about what happened (errors, results, a reached limit) are snackbars from the bottom (`SnackbarHost`): they go
  by themselves and have a close button. Nothing else of ours floats over content, apart from the offline overlay,
  the sessions menu and live voice. No fixed bars over lists: what sits above a list scrolls with it (`LocalListHeader`).
- The launcher icon and the in-app mark come from the brand kit in `branding/` (read `branding/BRAND.md`): the
  launcher icon is `branding/app-icons/android/res` as is; the mark is `res/drawable*/mindwheel_mark*.xml`. Its teal
  is the brand colour (`ui/Theme.kt`).
- No comments that restate code.
