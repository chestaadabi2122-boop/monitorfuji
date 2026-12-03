# Fuji Monitor

Android app that turns your phone into a live-view monitor for a Fujifilm X-S10 over Wi-Fi.
Screen rotation is supported (portrait and landscape).

## Get the APK (no Android Studio needed)

1. Upload all files in this project to a GitHub repository, so that `settings.gradle.kts` is visible in the list.
2. If the `.github` folder is missing: Add file > Create new file, type `.github/workflows/build.yml`, paste the text from `workflow-copy.txt`, then Commit.
3. Open the **Actions** tab, click **Build APK**, wait for the green check.
4. Open the finished run, scroll to **Artifacts**, download **FujiMonitor-apk**.
5. Unzip, copy `app-debug.apk` to your phone, tap it and allow "Install unknown apps".

## Use

1. Camera: turn on Wi-Fi / remote mode.
2. Phone: join the camera's Wi-Fi (FUJIFILM-X-S10...). Choose "stay connected" if asked about no internet.
3. Open Fuji Monitor, tap **Connect**. Tap **Log** for debug messages.

## Files

| File | Purpose |
|------|---------|
| `app/src/main/java/com/example/fujimonitor/FujiClient.kt` | Camera connection and live view |
| `app/src/main/java/com/example/fujimonitor/MainActivity.kt` | Screen and buttons |
| `app/src/main/AndroidManifest.xml` | Permissions and rotation setting |
| `.github/workflows/build.yml` | Builds the APK on GitHub |

