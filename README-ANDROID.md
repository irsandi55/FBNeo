# FBNeo Android

A lightweight Android arcade frontend built around the FBNeo Libretro core and
the LibretroDroid Android frontend.

## Current features

- Home screen with a persistent local ROM library and a custom app icon.
- Import ROM files from Android document storage.
- On-screen arcade controls and external gamepad input.
- Three save-state slots per game, using LibretroDroid's native
  `serializeState()` and `unserializeState()` APIs.
- FBNeo and LibretroDroid license texts remain available from the About menu.
- ARM64-v8a and ARMv7 support.

## Build

1. Open the GitHub Actions tab.
2. Select **Build Android APK**.
3. Run the workflow.
4. Download the `FBNeo-Android-debug` artifact from the completed run.

The workflow checks out the LibretroDroid frontend, downloads the published
Android FBNeo core for ARM64 and ARMv7, and builds a debug APK. The current
build uses the published Android core binaries; it does not compile the desktop
C++ source in this repository into an Android core.

## Use

Open FBNeo Android and choose **Tambah ROM** to import a game. Imported files
are copied into the app's private storage and remain in the library after the
app is closed. Select a game to start playing. Use **Simpan** or **Muat** in
the game toolbar to select one of three state slots. State files are stored
separately for each imported game.

The app does not include game ROMs or BIOS files. Only use files that you are
legally allowed to use. Some arcade systems require separate BIOS files in the
emulator's system directory.

## Notes

- Minimum Android version: Android 5.0 (API 21).
- Included CPU architectures: ARM64-v8a and ARMv7.
- FBNeo is subject to the non-commercial source license in `src/license.txt`
  and the additional third-party licenses listed there.
- LibretroDroid is a separate GPL-3.0-licensed project used as the Android
  frontend. Its source is fetched from the public repository during the build.
- No copyrighted game ROMs are distributed by this project.
- The FBNeo core binary is obtained from the Libretro Android buildbot.
