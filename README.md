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

- `compileSdk` / `targetSdk` 36, `minSdk` 26.
- Kotlin 2.2.21, Compose BOM 2026.12.00, Material3 1.5.0, AGP 8.13.2, Gradle 8.14.3.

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

## Where this repository comes from

Copied from `auroxion/ZygOS-Droidspaces` at commit `105481b`, where this app lived in
`m3e-joiner/`. Here it is the repository root, and `.github/workflows/m3e-joiner.yml` builds
the debug APK on every push and publishes it as the `m3e-joiner-v1.0` release asset. The file
history carried over from that repository.
