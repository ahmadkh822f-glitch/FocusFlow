FocusFlow release signing
=========================

The Android build looks for a release keystore at:

    keystore/focusflow-release.jks

or at the path in the FOCUSFLOW_KEYSTORE_PATH environment variable.

If no release keystore exists, the build signs the release APK with the
standard Android debug key so it stays installable for local testing.
Never ship a debug-signed or ephemeral-key APK to Google Play.

1. Create a keystore once (keep it safe, never commit it)
---------------------------------------------------------

    keytool -genkeypair -v ^
      -keystore keystore/focusflow-release.jks ^
      -storepass <STORE_PASSWORD> ^
      -keypass <KEY_PASSWORD> ^
      -alias focusflow ^
      -keyalg RSA -keysize 2048 -validity 10000 ^
      -dname "CN=FocusFlow, OU=Mobile, O=FocusFlow, C=US"

On macOS/Linux use backslashes instead of carets. Back up the .jks file and
both passwords: losing them means you cannot publish updates to the same app
listing.

2. Local release build
----------------------

Set the environment variables before running Gradle (PowerShell example):

    $env:FOCUSFLOW_KEYSTORE_PATH      = "keystore/focusflow-release.jks"
    $env:FOCUSFLOW_KEYSTORE_PASSWORD  = "<STORE_PASSWORD>"
    $env:FOCUSFLOW_KEY_ALIAS          = "focusflow"
    $env:FOCUSFLOW_KEY_PASSWORD       = "<KEY_PASSWORD>"
    gradle :app:assembleRelease

The APK is written to app/build/outputs/apk/release/app-release.apk.

3. GitHub Actions release signing
---------------------------------

Add these repository secrets (Settings > Secrets and variables > Actions):

    KEYSTORE_BASE64     Base64 text of focusflow-release.jks
    KEYSTORE_PASSWORD   Keystore password
    KEY_ALIAS           Key alias (for example: focusflow)
    KEY_PASSWORD        Key password (optional, defaults to KEYSTORE_PASSWORD)

Create KEYSTORE_BASE64 on Windows with:

    [Convert]::ToBase64String([IO.File]::ReadAllBytes("keystore\focusflow-release.jks"))

or on macOS/Linux with:

    base64 -w 0 keystore/focusflow-release.jks

The workflow .github/workflows/build-apk.yml decodes the keystore, builds the
release APK and uploads it as the "FocusFlow-apk" artifact.

If KEYSTORE_BASE64 is not configured, the workflow generates a throwaway CI
key so the build still succeeds; that APK is installable but cannot replace a
properly signed release later.
