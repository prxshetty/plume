# Plume

[![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)](#)
[![App ID](https://img.shields.io/badge/app%20id-com.prxshetty.plume-3DDC84)](#)
[![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

Plume is my personal fork of the open-source **Hex** Android dictation keyboard ([anomalyco/hex](https://github.com/anomalyco/hex)). It keeps Hex’s on-device speech, offline models and no-telemetry privacy, and adds the things I reach for: an optional AI assistant, live dictation, a leaner strip and a few fixes. It installs beside the official Hex app, on Android 12 or later (ARM64).

## What Plume adds

What is different from the base Hex Android app, briefly:

| Area | Change |
| --- | --- |
| Ask (AI) | Optional replies from any OpenAI-compatible endpoint, slid up from the Hex key, with screen context (Off, Text or Picture), reply options or one answer |
| Ask (AI) | Tap a result to replace or insert, slide left to regenerate, and one Undo key for Ask, autocorrections and dictation |
| Ask (AI) | Text and instruction sent apart, with fixes for cancel, regenerate, stale callbacks, clipped results and a release-only crash |
| Live dictation | Streaming transcript in the composing region, a streaming cursor, and cached text on return |
| Strip & tools | Individual strip tools, an optional menu key, and a persistent Undo key |
| Settings | Appearance, key colours, style descriptions, a floating test keyboard, and reorganized dictation, sound and suggestion settings |
| Speech models | A model picker with downloads, latency settings, live stats and an accuracy legend; Whisper base by default |
| Look & feel | Rounded recording well, emoji panel at keyboard height, and the progress ring beside cancel |
| Identity & build | Renamed to Plume (`com.prxshetty.plume`) with a new mark; CI builds a release on every push |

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
