# Loopvid Android TV architecture

## Scope and stack

Loopvid is a single-screen Android TV app written in Kotlin. It continuously plays one bundled video in fullscreen, with no app controls or other on-screen GUI. It uses AndroidX Media3 ExoPlayer, `PlayerView`, JDK 17, Gradle Kotlin DSL, `compileSdk = 35`, `targetSdk = 35`, and `minSdk = 23`.

The public `nails808/vidloop` GitHub repository is both source control and the release distribution channel. Pushes to `main` build and publish a signed APK as the latest GitHub Release. The app can update a previously installed signed release from that channel.

## Project layout

```text
loopvid/
  .github/workflows/release.yml
  app/
    build.gradle.kts
    src/main/
      AndroidManifest.xml
      java/com/loopvid/tv/MainActivity.kt
      java/com/loopvid/tv/updater/AppUpdater.kt
      java/com/loopvid/tv/updater/ReleaseVersion.kt
      res/raw/video.mp4
      res/xml/update_file_paths.xml
    src/test/java/com/loopvid/tv/updater/ReleaseVersionTest.kt
  docs/architecture.md
  gradle/libs.versions.toml
```

Replace `app/src/main/res/raw/video.mp4` to change the bundled media. Android resource names must remain lowercase. If the resource is missing or cannot be decoded, the app logs an error instead of displaying app UI.

## Alt mode (hidden 1337 toggle)

The app integrates PWall's functionality as `AltModeActivity`, a separate activity in the same signed APK: a search panel that fetches shuffled results, resolves HLS streams, and plays them fullscreen with quality fallback and next/previous/play-pause remote controls. The reference clone lives in the local-only `PWall/` directory (git-ignored); only the integrated source is committed, and PWall's own signing keystore/credentials are never copied — releases use Loopvid's CI signing secrets.

A shared `DigitSequenceTracker` watches remote digit keys (including numpad keys) in both activities. Entering **1-3-3-7** in the looping-video activity launches altmode; entering it again in altmode finishes the activity and returns to the bundled looping video. Progress resets after a gap of more than 3 seconds between digits or on a wrong digit (a `1` starts a new attempt). Digits are intercepted only when the sequence completes, so altmode search input keeps working normally.

## Playback and interaction

- Render one `PlayerView` filling the activity, disable its controller and buffering indicator, and apply immersive fullscreen flags.
- Keep `REPEAT_MODE_OFF`. Media3's internal repeat does not emit `STATE_ENDED`; Loopvid therefore handles the end explicitly. On `STATE_ENDED`, a foreground activity calls `stop()`, seeks to the default position, calls `prepare()` again, and sets `playWhenReady = true`. This resets the raw-resource data source and decoder at every loop.
- A foreground-only watchdog checks playback once per second. If the player reports ready and wants to play but its position has not advanced for three checks, the same reset/restart path runs. Player errors are logged and retried through a delayed, bounded restart path.
- Playback pauses while the activity is backgrounded and resumes on return. If it ended in the background, resume restarts from the beginning. Enter/DPAD centre resumes paused playback or restarts ended playback. Back uses normal Android activity behaviour and exits.
- Release the player and stop updater/watchdog work when the activity is destroyed.

## Automatic updates

On every fresh activity launch, `AppUpdater` queries `https://api.github.com/repos/nails808/vidloop/releases/latest` on a single background executor. It compares stable numeric release tags with the installed `versionName`; malformed or non-newer tags are ignored.

For a newer release, the app:

1. Finds the `loopvid.apk` asset and downloads it over HTTPS to the private update cache.
2. Verifies the asset's GitHub-provided SHA-256 digest when available.
3. Uses Android package metadata to verify the application ID, a newer embedded version, and the same signing certificate as the installed app.
4. Grants the system package installer read access through a non-exported `FileProvider` and opens the installer.

The app declares `INTERNET` and `REQUEST_INSTALL_PACKAGES`. Android may show its system installer confirmation or unknown-apps permission screen; there is no custom Loopvid update UI. After granting unknown-apps permission, reopening Loopvid retries the update using the validated cached APK when possible. Fully silent installation would require Device Owner or equivalent privileged access and is not implemented.

Network/API failures, GitHub rate limits, malformed responses, integrity failures, and signature mismatches are logged without interrupting playback. The app contains no GitHub token and never writes update files into source control. Debug installations signed with a different key cannot update to the release APK.

## TV manifest and installer access

- `MainActivity` is exported with both `MAIN`/`LAUNCHER` and `LEANBACK_LAUNCHER` intent filters and locked to landscape.
- `android.software.leanback` is required; touchscreen is not required.
- The update `FileProvider` is non-exported, uses grant-based URI access, and exposes only `cacheDir/updates/`.
- No TV banner is currently supplied.

## Build, CI and release

CI installs Temurin JDK 17, Gradle 8.9, Android SDK platform 35 and build-tools 35.0.0. `workflow_dispatch` runs `:app:testDebugUnitTest` and `:app:assembleRelease` (signed, using the repository secrets) without publishing.

When repository variable `RELEASE_ENABLED` is `true`, a push to `main` builds `:app:assembleRelease`, verifies the APK signature with `apksigner`, and creates a latest GitHub Release. The run number supplies `versionCode`, `versionName = 1.0.<run number>`, and tag `v1.0.<run number>`. Existing tags fail rather than being overwritten.

The release keystore is supplied through the four GitHub Actions signing secrets (currently the imported PWall keystore; format selected by the `ANDROID_KEYSTORE_TYPE` repository variable, default PKCS12) and decoded only into the runner's temporary directory. Signing material, passwords and tokens must never be committed. Keep an offline backup of the release keystore: the updater and Android itself require certificate continuity for upgrades.

## Verification checklist

1. Run unit tests and a signed release build in CI before merging changes.
2. Verify a signed release build, signature, package ID and increasing version metadata.
3. On the target TV, confirm multiple complete video loops, foreground/background recovery, Enter/DPAD behaviour, fullscreen playback and Back exit.
4. Install an older signed release, reopen it with networking available, and confirm the newer APK downloads and Android's installer opens.
5. Confirm unknown-app permission handling, cancellation, offline behaviour, GitHub API failure, and rejection of a differently signed APK.
6. Verify the updated app reports the new version and does not repeatedly offer the same release.
