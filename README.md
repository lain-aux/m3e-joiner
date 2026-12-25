# M3E Joiner

A small Material 3 Expressive app for Android that joins split files: pick the parts (or a whole
folder), check the order, join them into one file, and delete the parts once the join has been
checked.

## What it does

- **Pick the parts** through the system file picker (Storage Access Framework), several at once, or
  pick a folder and take every file directly inside it. No storage permission is requested; the app
  only holds the per-file grants the pickers return.
- **Sort naturally.** A run of digits compares as a number, so `part-1000` comes after `part-999`
  and not after `part-100`. The order is shown with numbers, and the arrow buttons on each row move
  a part up or down before joining.
- **Join by streaming.** Parts are copied one megabyte at a time into a temporary file in the app's
  cache, then copied to the destination you pick. Nothing is buffered in memory, so multi-gigabyte
  parts are fine. Progress shows the current part, the byte count, the percentage and the rate, and
  Cancel stops it at the next chunk.
- **Check before deleting.** The parts are deleted only if the join finished *and* the written file
  matches the total size of the parts. If anything fails or is cancelled, the destination file is
  removed and no part is touched.
- **Say what will be deleted.** The confirmation dialog names the output, the total size, and (with
  the switch on) the parts that will be removed. Deletion goes through the same SAF grants.

## Material 3 Expressive

`MaterialExpressiveTheme` with the expressive motion scheme, wide corner shapes, the expressive
button shape pairs (`ButtonDefaults.shapes()`), tonal and filled components, and dynamic colour on
Android 12+ with the app's own palette as the fallback. Dark and light both work.

## Build

```bash
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

- `compileSdk` / `targetSdk` 37, `minSdk` 26.
- AGP 9.5.3, Gradle 9.9.4, Kotlin 2.2.21 (AGP 9 has built-in Kotlin support, so the
  `org.jetbrains.kotlin.android` plugin is not applied), Compose BOM 2026.09.00 (Compose 1.12.1),
  Material3 1.5.0.
- Two version constraints worth knowing: the expressive API (`MaterialExpressiveTheme`,
  `MotionScheme`, `ButtonDefaults.shapes()`) is `internal` in Material3 1.4.0 and public in 1.5.0,
  and Material3 1.5.0 needs AGP 9.1 or newer. Compose 1.13.1 needs compileSdk 37.1, which is why
  the BOM is 2026.09.00 and Material3 is pinned to 1.5.0 on top of it.

## Layout

```
app/src/main/java/com/auroxion/m3e/joiner/
  MainActivity.kt        hosts the Compose tree
  JoinerViewModel.kt     part list, ordering, the join run, verification, deletion
  JoinEngine.kt          PartItem, JoinState, the streaming copy, byte formatting
  NaturalOrder.kt        the natural (numeric) name comparator
  Saf.kt                 name/size queries, folder listing, document deletion
  ui/JoinerScreen.kt     the screen: empty state, part rows, progress, dialogs
  ui/Theme.kt            MaterialExpressiveTheme, colours, shapes
```
