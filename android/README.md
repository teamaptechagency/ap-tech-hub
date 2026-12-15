# AP Tech Hub for Android

The app opens the Hub sign-in page in Android System WebView. The Hub chooses the workspace for the signed-in account. The toolbar reloads the current page and has no address field. External HTTPS links open in their own apps.

## Local build

Use JDK 17, Gradle 9.3.1, Android SDK 36 and build tools 36.0.0. From the android directory run `gradle :app:assembleDebug :app:lintDebug`. Debug builds install as `com.aptechagency.hub.debug`.

## Updates

1. Update `apVersionName` and increment `apVersionCode` in gradle.properties.
2. Run the **Publish Android app** workflow. It uses the repository signing secrets and checks the certificate against signing-public.json. Keep the same package and signing key for upgrades.
3. Verify the published APK checksum and install over the previous release on a test device. Test sign-in, Refresh, Back, file upload and download.
4. Install a copy of the signed APK outside the Hub's web root. Set `ANDROID_APK_FILE` to its absolute path, `ANDROID_APK_URL` to the HTTPS mirror, and `ANDROID_APP_VERSION` and `ANDROID_APK_SIZE` to match. Restart the Hub and compare the checksum from `/api/download/android` with the signed release.

The app requires a network connection and a current Android System WebView. Its cookies are separate from the device browser.
