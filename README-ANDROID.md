# FBNeo Android port

This repository now contains an Android application shell that uses the FBNeo
libretro core through the LibretroDroid Android frontend.

## Build

1. Open the GitHub Actions tab.
2. Select **Build Android APK**.
3. Run the workflow.
4. Download the `FBNeo-Android-debug` artifact from the completed run.

The workflow checks out the LibretroDroid frontend, downloads the published Android
FBNeo core for ARM64 and ARMv7, and builds a debug APK. The current first version
uses those published core binaries; it does not yet compile the desktop C++ source
in this repository into an Android core. Changes to the desktop emulator source
will therefore not change the packaged core until a source-based Android build is added.

## Use

Open FBNeo Android and choose a ROM file from the device. The app does not
include game ROMs or BIOS files. Only use files that you are legally allowed
to use. Some arcade systems require separate BIOS files in the emulator's
system directory.

The first version provides ROM selection, on-screen directional and action
buttons, and external gamepad input. Save states, remapping, and more detailed
settings are not included yet.

## Notes

- Minimum Android version: Android 5.0 (API 21).
- Included CPU architectures: ARM64-v8a and ARMv7.
- FBNeo is subject to the non-commercial source license in `src/license.txt`
  and the additional third-party licenses listed there.
- LibretroDroid is a separate GPL-3.0-licensed project used as the Android
  frontend. Its source is fetched from the public repository during the build.
- No copyrighted game ROMs are distributed by this project.
- The FBNeo core binary is obtained from the Libretro Android buildbot; the app
  frontend source is fetched from the public LibretroDroid repository.
