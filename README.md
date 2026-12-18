# FocusFlow (Android WebView wrapper)

A lightweight, fully offline Android app that wraps the single-file FocusFlow
web app (`app/src/main/assets/index.html`) in a Kotlin `WebView`.

## What is inside

- `app/src/main/assets/index.html` - the FocusFlow web app (HTML/CSS/JS, no
  external assets or network requests). Served at
  `https://appassets.androidplatform.net/assets/index.html` through
  `WebViewAssetLoader`.
- `app/src/main/java/com/focusflow/app/MainActivity.kt` - Kotlin host:
  - JavaScript, DOM storage and database enabled; file access disabled.
  - Edge-to-edge layout with system bar / cutout / IME inset padding and a JS
    theme bridge that keeps the status bar icons and background in sync with
    the app's light / dark / sepia themes.
  - `OnBackPressedCallback` that navigates WebView history first (closes modals
    that pushed history state) and otherwise exits.
  - `DownloadListener` that saves `data:` JSON backups to `Downloads` through
    MediaStore on Android 10+ (with a storage-permission fallback for
    Android 8/9) and shows a toast.
  - `WebChromeClient.onShowFileChooser` for JSON backup import via the system
    document picker.
  - Vibration permission for break alerts (`navigator.vibrate`).
- Launcher icons generated from `icon.jpg`:
  - Legacy square and round PNGs for mdpi, hdpi, xhdpi, xxhdpi and xxxhdpi.
  - Adaptive icons (`mipmap-anydpi-v26`) with a gradient background and a
    padded foreground whose artwork sits inside the 66dp safe zone.
- `.github/workflows/build-apk.yml` - builds the release APK on GitHub
  Actions and uploads it as the `FocusFlow-apk` artifact.
- `keystore/README.txt` - how to create and configure a release keystore.

## Build requirements

- JDK 17
- Android SDK Platform 35 and Build-Tools (set `ANDROID_HOME` or
  `ANDROID_SDK_ROOT`, or open the project in Android Studio)
- Gradle 8.9 (AGP 8.7.3, Kotlin 2.0.21)

This project was authored in an environment without a JDK or Android SDK, so
the APK has not been compiled locally. Two ways to produce it:

### Option A - GitHub Actions (no local toolchain needed)

1. Push this folder to a GitHub repository (the workflow runs on push to
   `main`/`master` or manually via **Actions > Build FocusFlow APK > Run
   workflow**).
2. Optional: add the `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and
   `KEY_PASSWORD` secrets described in `keystore/README.txt`. Without them
   the APK is signed with an ephemeral CI key.
3. Download `FocusFlow.apk` from the workflow run's **Artifacts** section.

### Option B - Android Studio or a local Gradle install

1. Open this folder in Android Studio (it will use JDK 17 and the Android
   SDK), or install Gradle 8.9 and export `ANDROID_HOME`.
2. Optional: generate wrapper scripts once with `gradle wrapper --gradle-version 8.9`
   (the binary `gradle-wrapper.jar` is intentionally not committed).
3. Build:
   - `gradle :app:assembleRelease` (PowerShell/cmd) or `./gradlew :app:assembleRelease`
   - Or **Build > Generate App Bundles or APKs > Generate APKs** in Android Studio.
4. The APK is written to `app/build/outputs/apk/release/app-release.apk`.
   Copy it to `FocusFlow.apk` if you want the same file name used by CI.

Release signing is optional; see `keystore/README.txt`. Without a keystore
the release APK is signed with the debug key and remains installable.
