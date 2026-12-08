# Plume

[![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)](#)
[![App ID](https://img.shields.io/badge/app%20id-com.prxshetty.plume-3DDC84)](#)
[![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

Plume is my personal fork of the open-source **Hex** Android dictation keyboard ([anomalyco/hex](https://github.com/anomalyco/hex)). It keeps Hex’s on-device speech, offline models and no-telemetry privacy, and adds the things I reach for: an optional AI assistant, live dictation, a leaner strip and a few fixes. It installs beside the official Hex app, on Android 12 or later (ARM64).

## What Plume adds

Additions, improvements and fixes over the base Hex Android app:

| Area | Change | Kind |
| --- | --- | --- |
| Ask (AI) | Optional AI replies from any OpenAI-compatible endpoint, one tap from the Hex key, with three reply options or one answer | Added |
| Ask (AI) | Screen context: Off, Text (the app’s visible words) or Picture (a screenshot), with an optional accessibility grant | Added |
| Ask (AI) | Result cards: tap to replace the text Ask read or insert at the cursor, slide left to regenerate | Added |
| Ask (AI) | Text and instruction sent as separate fields; a selection is the text to edit and the rest is the instruction | Improved |
| Ask (AI) | One Undo key takes back an Ask edit, an autocorrection or a dictation, at the strip’s left | Improved |
| Ask (AI) | Fixed a stuck state after cancel, the regenerate threshold, a stale picture callback, clipped long results and a release-only R8 crash | Fixed |
| Ask (AI) | Ask folded into the Hex key (slide up), with the mark animating in place while it works | Improved |
| Live dictation | Streaming transcript inside the composing region, cut-point insertion and seam trimming | Added |
| Live dictation | Streaming-cursor setting, and cached text restored when the keyboard returns | Added |
| Live dictation | A foreground service keeps the microphone alive; fixed session IDs, aborted sessions and begin failures | Fixed |
| Strip & tools | Individual strip tools (emoji, paste, clipboard, undo) and an optional Hex menu key | Added |
| Strip & tools | A persistent Undo key that survives suggestions, instead of a tool hidden with them | Improved |
| Settings | Appearance section, key-colour picker, and reorganized dictation, sound and suggestion-strip settings | Added |
| Settings | Style descriptions, clearer cleanup notes, and a floating test keyboard | Added |
| Look & feel | Rounded recording well, emoji panel at keyboard height, and the progress ring beside cancel | Improved |
| Speech models | A model picker with download progress, cancel and delete | Added |
| Speech models | Whisper base as the default, and a working setup download button | Improved |
| Speech models | Latency settings, live performance stats and an accuracy legend | Added |
| Identity | Renamed to Plume (`com.prxshetty.plume`), with a new mark and app label | Added |
| Build | CI tests and publishes a release on every push, with refreshed GitHub Actions | Improved |

## Build locally

Use JDK 21, Android SDK platform 36, NDK `27.2.12479018` and CMake `3.22.1`.

```sh
cd android
./gradlew testDebugUnitTest assembleRelease
```

The APK is written to `android/app/build/outputs/apk/release/app-release.apk`.

Release signing reads `HEX_ANDROID_KEYSTORE_PROPERTIES` (or `~/.config/hex-android/keystore.properties`). The personal key for this fork is in `~/.config/hex-android-mine/keystore.properties`:

```sh
export HEX_ANDROID_KEYSTORE_PROPERTIES="$HOME/.config/hex-android-mine/keystore.properties"
```

CI receives the same key from repository secrets. Release builds use the app ID `com.prxshetty.plume`, debug builds `com.prxshetty.plume.debug` and preview builds `com.prxshetty.plume.preview`. `hexVersionCode` and `hexVersionName` Gradle properties may override the version. The upstream feedback key is removed, so these builds have no **Send feedback** button.

## Sync with upstream

```sh
git fetch upstream dev
git subtree pull --prefix=android upstream dev --squash
```

The first clone needs the remote:

```sh
git remote add upstream https://github.com/anomalyco/hex.git
```

After a pull, check `android/app/build.gradle.kts` and `android/gradle.properties` for conflicts with the changes here.
