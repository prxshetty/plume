# Plume

[![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)](#)
[![App ID](https://img.shields.io/badge/app%20id-com.prxshetty.plume-3DDC84)](#)
[![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

Plume is my personal fork of the open-source **Hex** Android dictation keyboard ([anomalyco/hex](https://github.com/anomalyco/hex)). It keeps Hex’s on-device speech, offline models and no-telemetry privacy, and installs beside the official Hex app on Android 12 or later (ARM64).

## Highlights

- **Dictation keeps going in the background.** A microphone foreground service keeps recording and transcribing after the keyboard hides or you switch apps. While you’re away the transcript is buffered, then inserted only in the original app — its field, or the next one there if it’s gone — never in whatever app is in front. While the keyboard is up, the transcript streams live into the composing region, streaming cursor included.
- **Ask, an optional AI assistant.** Slide up on the Hex key to send the field’s text to any OpenAI-compatible endpoint, with screen context Off, Text or Picture. You get three reply options or one answer: tap to replace or insert, slide left to regenerate.

## What else Plume adds

| Area | Change |
| --- | --- |
| Speech models | A picker with downloads, latency settings, live stats and an accuracy legend; Whisper base by default |
| Strip & settings | Individual strip tools, an optional menu key, and one persistent Undo for Ask, autocorrections and dictation; a choice of 1–5 strip suggestions (three by default) and, with Clipboard history on, a clipboard chip at the strip's edge that opens your copies mid-word without displacing a suggestion (Clipboard history also keeps copied images: the Clipboard page shows each in a two-column grid, images with their thumbnail, the just-copied strip chip is a compact pill sized to its contents — thumbnail labelled Image for a picture, the first three words for a text, dismiss × inside the pill — and tapping inserts an image where the editor accepts it or leaves it on the clipboard for the editor's paste, and Ask attaches pictures Plume inserted in the field for vision endpoints, retrying once with an [Image] placeholder for text-only ones — and with Add screenshots on, newly saved screenshots are kept too, since Android saves a screenshot without putting it on the clipboard); style descriptions, a floating test keyboard, and reorganized dictation, sound and suggestion settings |
| Look & build | A full-surface theme gallery — a photo card first (your own downscaled photo as the panel, behind a luminance scrim), then System Auto, Dynamic Colour from your wallpaper, Default Light and Dark, and eight curated palettes (Midnight, Forest Deep, Ember Sunset, Wine, Lavender Haze, Rose Milk, Ocean Mist, Ink Mono) — each card previewed as a miniature keyboard drawn from its palette, and a theme sets the panel, keys, pop-ups, labels and accent together. Per-surface colour overrides (key face, text, on-tap pop-up, background with optional gradient) layer on the base palette and are cleared by picking a theme; key shapes are rounded, pill, square, none or a custom radius. Rounded recording well, emoji panel at keyboard height, progress ring beside cancel; renamed to Plume (`com.prxshetty.plume`) with a new mark, and CI builds a release on every push |

Full behaviour and privacy notes are in [android/README.md](android/README.md).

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
