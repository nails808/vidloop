# Loopvid

A fullscreen Android TV app that automatically and continuously plays one bundled video. It has no on-screen controls or menus. The TV remote's Back button exits; Enter/centre resumes playback if it is paused or has ended.

## Add the video

The bundled video lives at **`app/src/main/res/raw/video.mp4`**. To change it, replace that file and build a new release. Keep the filename exactly `video.mp4`; Android resource filenames must be lowercase. The app logs a clear error and remains on a clean black screen if the asset is missing or cannot be decoded.

## Automatic updates

On each fresh app launch, Loopvid queries the latest release in the public `nails808/vidloop` GitHub repository. If the release tag is numerically newer than the installed `versionName`, the app downloads `loopvid.apk` over HTTPS, verifies its SHA-256 digest when GitHub provides one, checks the application ID and signing certificate, and opens Android's package installer.

Loopvid has no custom update GUI. Android may display its system install confirmation and may first require **Install unknown apps** permission for Loopvid. After granting that permission, reopen Loopvid to continue the update. A normal sideloaded app cannot perform a completely silent install without privileged Device Owner access. Updates require the same signing certificate as the installed app; a debug installation cannot update directly to a differently signed release.

Update failures, including GitHub rate limits or unavailable networking, are logged and do not interrupt normal video playback. The app does not contain a GitHub token. This self-update distribution is intended for GitHub Releases rather than Google Play.

## Alt mode (hidden 1337 toggle)

Loopvid has a hidden second mode, **altmode**, integrated from the PWall app: a search panel that streams shuffled HLS videos with quality fallback, next/previous/play-pause remote controls, and Back to leave playback.

- In the normal looping-video screen, press **1 → 3 → 3 → 7** on the TV remote to enter altmode.
- In altmode, press **1 → 3 → 3 → 7** again to return to the original bundled looping video.
- The sequence resets if more than 3 seconds pass between digits or a wrong digit is pressed.

The PWall functionality was copied into this app as `AltModeActivity`. The reference clone at `PWall/` is local-only (see `.gitignore`) and is not committed to this repository; neither are PWall's signing keystore or credentials. Loopvid releases keep using Loopvid's own CI signing secrets, so automatic updates remain valid.

## Build

Use Android Studio with JDK 17 and Android SDK 35 installed, and run the `:app:assembleDebug` Gradle task. CI installs Gradle 8.9 (compatible with the project's Android Gradle Plugin 8.7.3) because this repository does not include a Gradle wrapper.

```sh
gradle :app:assembleDebug
```

The project targets Android TV, with target SDK 35 and minimum SDK 23. Confirm compatibility with the intended device fleet before release.

The `workflow_dispatch` action provides a manual validation run. It runs the unit tests and builds a signed release APK (using the signing secrets) without publishing a release. On pushes to `main`, the workflow runs the same validation-only tasks while the repository Actions variable `RELEASE_ENABLED` is not exactly `true`.

## Signed GitHub releases

Once enabled, each push to `main` builds a signed release APK and publishes it as the latest GitHub Release. Before enablement, pushes to `main` only run validation: they do not use signing secrets or publish a release. To safely bootstrap CI:

1. Configure the four signing secrets below, then push the workflow to `main` with `RELEASE_ENABLED` unset (or set to anything other than `true`).
2. Confirm the `main` push workflow completes successfully, including both unit tests and the signed release APK build. You can also run the `workflow_dispatch` validation manually.
3. In the repository, open **Settings → Secrets and variables → Actions → Variables → New repository variable** and set `RELEASE_ENABLED` to the exact value `true`.
4. Make a new push to `main`. That push runs the signed release job and publishes the APK. Subsequent pushes to `main` also release; manual dispatch continues to run validation only.

Do not enable `RELEASE_ENABLED` until the validation run is known good and the signing secrets below are configured. The workflow uses the monotonically increasing GitHub Actions run number for `versionCode`, `versionName` (`1.0.<run number>`) and tag (`v1.0.<run number>`). A release/tag conflict fails rather than replacing a previous release. The workflow requires Gradle 8.9, JDK 17 and Android SDK 35/build-tools 35.0.0.

The repository signing secrets currently hold the imported PWall release keystore (a local backup copy is kept in the git-ignored `signing/` folder; passwords are also in macOS Keychain). Keep a secure offline backup and confirm that you control the signing identity. Losing this key prevents updates to installations signed with it, and switching keys requires a fresh install on TVs. In the repository, open **Settings → Secrets and variables → Actions → New repository secret** and configure all four secrets:

- `ANDROID_KEYSTORE_BASE64`: base64-encoded contents of the keystore file (for example, create it locally with `base64 < release.p12`, then paste the output).
- `ANDROID_KEYSTORE_PASSWORD`: keystore password.
- `ANDROID_KEY_ALIAS`: key alias in the keystore.
- `ANDROID_KEY_PASSWORD`: password for that key.

Do not commit the keystore, passwords, or encoded keystore. The workflow decodes the base64 secret to a mode-restricted keystore file under the runner's temporary directory (format selected by the `ANDROID_KEYSTORE_TYPE` repository variable, default PKCS12), passes only the file path and required credentials to Gradle, verifies the resulting APK signature, then removes the temporary file even if the job fails. The Gradle release task fails if a required signing value or keystore file is missing; no debug or unsigned fallback is used. Signing secrets are used by the release job and by validation builds to produce a signed release APK; validation never publishes a release. Verify the APK and test install/upgrade on the target TV hardware before relying on a production release.
