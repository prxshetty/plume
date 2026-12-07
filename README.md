# Hex Mine

A personal fork of the **open-source Hex** Android app, upstream at [anomalyco/hex](https://github.com/anomalyco/hex). Hex is a great voice dictation keyboard; this repository is my copy of it so I can change it, build signed APKs in GitHub Actions and download them from [Releases](../../releases).

> **Status:** the app currently built here is upstream Hex with a different app ID and name. The goals below are plans, not shipped changes yet.

- **Download:** open [Releases](../../releases) and get the newest `hex-mine-*.apk`.
- **Android:** 12 or later, ARM64.
- **App ID:** `ly.anoma.hex.mine`, shown as **Hex Mine**. It installs beside the official Hex.
- **License:** MIT. See [LICENSE](LICENSE).

Every push to `main` runs the Android unit tests, builds a signed release APK and publishes it as a GitHub Release. All builds use the same signing key, so a newer APK installs over an older one without losing settings. If an earlier build was signed with a different key, uninstall it once first.

## Why this fork

Hex is close to what I want from a keyboard, but a few things get in the way. This is where I'll work through them:

- **Faster voice dictation.** Dictation is what I use most and it feels too slow today. The goal is to cut the wait between finishing a dictation and seeing the text on screen.
- **A minimal keyboard.** Keep the UI I like and remove the Hex menus and clutter I don't use, so the keys and the controls I reach for stay front and centre.
- **Show the useful tools.** Put the tools I actually use where I can see them instead of hiding them several taps deep.
- **Fix the small bugs.** A couple of bugs would take the upstream team time to address. They can be fixed here and shipped from Releases as soon as they are.

These are goals, not current features. Until they land, every build here is the upstream Android app wearing the **Hex Mine** identity.

## What is in this repository

| Path | Purpose |
| --- | --- |
| `android/` | The upstream Android project, imported with `git subtree`. Includes its app, unit tests and benchmarks. |
| `resources/audio/sounds/` | Desktop Hex's dictation sounds. The Android build reads them from here. |
| `tests/fixtures/hex-words/` | Shared Hex words file test fixtures. |
| `docs/specs/` | Shared specs referenced by the Android code. |
| `.github/workflows/android.yml` | Tests, builds the APK and publishes the release. |

The desktop, iOS and Rust parts of upstream are intentionally not included.

## Build locally

Use JDK 21, Android SDK platform 36, NDK `27.2.12479018` and CMake `3.22.1`.

```sh
cd android
./gradlew testDebugUnitTest assembleRelease
```

The APK is written to `android/app/build/outputs/apk/release/app-release.apk`.

Release signing reads `HEX_ANDROID_KEYSTORE_PROPERTIES` (or `~/.config/hex-android/keystore.properties`). The personal key for this fork is in `~/.config/hex-android-mine/keystore.properties`; point the variable at it:

```sh
export HEX_ANDROID_KEYSTORE_PROPERTIES="$HOME/.config/hex-android-mine/keystore.properties"
```

CI receives the same key from repository secrets.

## Current changes from upstream

The fork keeps its edits small so `git subtree` can still merge upstream work:

- Release builds use the app ID suffix `.mine` and the name **Hex Mine**; debug builds use `.mine.debug`.
- `hexVersionCode` and `hexVersionName` Gradle properties may override the version.
- The upstream feedback key is removed, so these builds have no **Send feedback** button.
- **Settings › Ask** (off by default) turns the text in the app's field into the prompt for an OpenAI-compatible endpoint and replaces it with a reply you pick. Screen context is an optional Off/Text/Picture row; nothing is sent until you tap Ask, and Android's accessibility permission is only needed for Text or Picture.

## Sync with upstream

```sh
git fetch upstream dev
git subtree pull --prefix=android upstream dev --squash
```

The first clone needs the remote:

```sh
git remote add upstream https://github.com/anomalyco/hex.git
```

After a pull, check `android/app/build.gradle.kts` and `android/gradle.properties` for conflicts with the fork changes listed above.
