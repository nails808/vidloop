# Loopvid Android TV architecture

## Scope and stack

Single-screen Android TV app that continuously plays one bundled video, with no visible controls or other on-screen UI. Use Kotlin, Android Studio/Gradle Kotlin DSL, and AndroidX Media3 ExoPlayer (`media3-exoplayer` and `media3-ui`). Media3 provides reliable local playback, looping and TV remote input without building a playback engine. Use a `PlayerView` with controls disabled as the full-screen video surface.

Use the Android Gradle Plugin and SDK versions supported by the chosen Android Studio installation; set a deliberate `minSdk` based on the actual TV device fleet rather than guessing a deployment target. Do not add a backend, account system, network permission, or analytics. No hosting/publishing target is specified, so release distribution and signing remain deployment decisions.

## Project layout

```text
loopvid/
  settings.gradle.kts
  build.gradle.kts
  gradle/libs.versions.toml           # optionally centralise plugin/dependency versions
  app/
    build.gradle.kts
    src/main/
      AndroidManifest.xml
      java/<package>/MainActivity.kt  # screen, player lifecycle, remote keys
      res/layout/activity_main.xml    # edge-to-edge PlayerView, no controls
      res/raw/video.mp4               # required user-supplied media (not included)
      res/values/strings.xml
      res/values/styles.xml
  docs/architecture.md
```

Put the video at **`app/src/main/res/raw/video.mp4`** (create `res/raw` if absent). The media file is intentionally absent from this source tree; the app checks for the resource at runtime, logs an actionable error if it is missing, and leaves the screen black without crashing. Add the file before building a distributable app. Reference it with `R.raw.video`; Android resource names must be lowercase with underscores. Keep the file within practical APK size limits; if the real asset is large, resolve packaging/distribution requirements before switching to an externally hosted asset.

## Playback and interaction

- Render a single `PlayerView` filling the window; disable its controller and hide system bars/overlays using immersive sticky fullscreen flags. Do not add buttons, labels, menus, or a focusable overlay.
- Create ExoPlayer for the activity, set the bundled raw-resource media item, enable `REPEAT_MODE_ONE`, prepare, and autoplay. On resume, ensure playback is active; on pause/stop, pause playback. Release the player when the activity is destroyed, and recreate/prepare it on a later activity start. Handle player errors explicitly (log a useful error; leave the screen clean rather than showing controls).
- The video surface should not intercept remote keys. With playback started automatically, Enter/center naturally has no visible effect; if playback is paused or ended, handle the TV select/center key to resume/play. Avoid consuming unrelated keys.
- Back exits the activity/app using normal Android back handling. Do not intercept it for a custom dialog.
- Keep the app foreground-only; no service or background playback is needed.

## TV manifest and launcher

- Declare the activity exported with the launcher intent filter: `MAIN` + `LAUNCHER`; add `LEANBACK_LAUNCHER` so it appears in Android TV launchers. Set `android:banner` to a suitable TV banner drawable when one is available; do not invent a final brand asset.
- Declare `android.software.leanback` as required for a TV-only app, and touchscreen as not required. Include an application/activity theme that supports fullscreen playback.
- Request no permissions for local bundled media. Do not declare internet access.
- Handle configuration changes only if deliberately supported; otherwise let Android recreate the activity and restore playback from the bundled resource.

## Build and verification

Build a debug APK with `./gradlew :app:assembleDebug` after provisioning a Gradle wrapper (none is included in this source tree), and install it on an Android TV emulator/device. Keep dependency/plugin versions pinned. A release build must use an externally provisioned signing configuration; never commit signing secrets.

QA checklist:

1. App appears in the TV launcher and starts without a touchscreen.
2. Video fills the display, controls/system chrome remain hidden, and no app GUI appears.
3. Playback starts on launch and loops seamlessly through repeated end-of-file transitions.
4. Enter/center while playing causes no unwanted UI; after pausing playback (including via lifecycle interruption), Enter/center resumes it.
5. Back exits; relaunch starts playback again.
6. Home/background and return, screen rotation/configuration recreation (if supported), and activity destruction do not leak the player or leave a black screen.
7. Missing/invalid media or decoder failure is logged and handled without a crash; test the actual target TV codec/resolution.
8. Verify APK size, orientation/aspect-ratio behaviour, and playback quality on the intended hardware before release.

## Deployment decision

Before producing a production release, Bobby must specify the target device fleet and distribution channel (for example, managed sideloading versus a TV app store). This determines SDK compatibility, signing, banner/branding requirements, and release procedure; none is assumed here.

## GitHub Actions build and release

The requested automation is a GitHub Actions workflow triggered by pushes to `main`. It builds a signed release APK, publishes that APK as a GitHub Release, and marks that release latest. Keep the workflow and all Gradle configuration in the repository; do not commit credentials or generated keystores.

### Build prerequisites and versioning

- Add and commit the Gradle Wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, and wrapper properties) pinned to a Gradle version compatible with AGP 8.7.3. Validate the wrapper JAR and distribution checksum; CI must use the wrapper, not a runner-global Gradle installation.
- Use a pinned Temurin JDK 17 and Android SDK setup in CI. Build `:app:assembleRelease`; retain the resulting APK path as the release asset. The app uses `compileSdk = 35`, `targetSdk = 35`, and `minSdk = 23`; verify compatibility with the intended device fleet and current distribution requirements before publishing.
- Replace the hard-coded release version with CI-injected `versionCode` and `versionName`. Derive a monotonically increasing code from GitHub Actions run number (or another explicitly chosen monotonic scheme), and a unique human-readable version such as `1.0.<run_number>`. Use the same value for the release tag (`v<versionName>`), release title, and APK metadata. Fail if the generated tag already exists; do not silently overwrite a published release. Retries should either reuse the original run's version/tag safely or be deliberately rerun as a new version.
- The bundled `app/src/main/res/raw/video.mp4` is present in the current checkout; CI should build that committed asset. Validate repository size/large-file suitability before pushing it to GitHub.

### Workflow and release permissions

Create `.github/workflows/release.yml`, with least-privilege permissions: `contents: write` for release creation and asset upload, and read-only access otherwise. Trigger only on pushes to `main`; avoid running release creation for pull requests or arbitrary branches. The job should check out the exact triggering commit, set up JDK/Android SDK, run the release build, verify that the APK exists and is signed, then create a non-draft, non-prerelease GitHub Release and upload the APK. Set `make_latest: true` explicitly when using the GitHub Releases API/action; configure the release action to use the generated version tag and fail on conflicts. Pin third-party Actions to reviewed full commit SHAs, not floating major tags. Do not expose signing secrets to untrusted pull-request workflows.

### Signing secrets (GitHub Actions repository secrets)

Use a dedicated Android release keystore owned and backed up by Bobby; losing it prevents future APKs from updating installations signed by it. Before enabling CI, Bobby must confirm this signing-key ownership/continuity and supply the secret values through the private repository's GitHub Actions secrets UI. Suggested secret names:

- `ANDROID_KEYSTORE_BASE64`: base64-encoded keystore file.
- `ANDROID_KEYSTORE_PASSWORD`: keystore password.
- `ANDROID_KEY_ALIAS`: signing key alias.
- `ANDROID_KEY_PASSWORD`: key password.

The workflow should decode the keystore to a temporary file outside the checkout, configure the Gradle `release` signing config from environment variables, and remove the temporary file even on failure. Gradle must fail closed if any secret is missing; it must never fall back to debug or unsigned signing. Ensure command output and build diagnostics do not print secret values. Configure secrets only after the private `vidloop` repository exists. No credentials belong in source, workflow literals, Gradle files, logs, or artifacts.

### Reliability, testing and operations

Before enabling releases, test the workflow on a non-publishing branch or with release creation disabled, verify signature and package metadata, and install/upgrade the produced APK on a target TV device. A main-branch push is a production publication, so changes to workflow/signing configuration require review. Preserve GitHub Actions logs and release assets; do not upload the keystore as an artifact. GitHub Releases provide the distribution and history, but do not replace an offline secure keystore backup. If a build or release step fails, fail the job without creating a misleading release; correct the issue and publish a new monotonically versioned build rather than replacing an existing release.

### Decisions required before implementation/publication

1. Bobby must provide/confirm the production keystore and signing-key ownership, and configure the four secrets above. Do not generate or assume a signing identity on Bobby's behalf.
2. Confirm whether `versionName` should follow the suggested `1.0.<run_number>` scheme, or provide a versioning policy. Confirm whether every push to `main`, including documentation-only changes, should publish.
3. Confirm release compatibility requirements for the intended Android TV fleet with target SDK 35 and minimum SDK 23.
4. Repository creation and push require an authenticated GitHub account with permission to create the private `vidloop` repository. Keep GitHub credentials out of the repository and workflow.
