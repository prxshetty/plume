# Hex Mine

A personal build of the Android app from [anomalyco/hex](https://github.com/anomalyco/hex), kept in this repository so it can be changed, built and downloaded from a phone.

- **Download:** open [Releases](../../releases) and get the newest `hex-mine-*.apk`.
- **Android:** 12 or later, ARM64.
- **App ID:** `ly.anoma.hex.mine`, shown as **Hex Mine**. It installs beside the official Hex.
- **License:** MIT. See [LICENSE](LICENSE).

Every push to `main` runs the Android unit tests, builds a signed release APK and publishes it as a GitHub Release. All builds use the same signing key, so a newer APK installs over an older one without losing settings. If an earlier build was signed with a different key, uninstall it once first.

## What is in this repository

| Path | Purpose |
| --- | --- |
| `android/` | The upstream Android project, imported with `git subtree`. |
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

## Changes from upstream

The fork keeps its edits small so `git subtree` can still merge upstream work:

- Release builds use the app ID suffix `.mine` and the name **Hex Mine**; debug builds use `.mine.debug`.
- `hexVersionCode` and `hexVersionName` Gradle properties may override the version.
- The upstream feedback key is removed, so these builds have no **Send feedback** button.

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
