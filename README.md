# AnyFilm Android

Native Android client for AnyFilm built with **Kotlin + Compose Multiplatform**.
This repository is standalone: it contains the shared Compose UI/logic
(`composeApp/src/commonMain`) plus the Android implementation
(`composeApp/src/androidMain`) and the Android unit tests
(`composeApp/src/androidUnitTest`). It has no iOS/desktop target and no Xcode
project.

- **Package / application id:** `com.anyfilm.app`
- **Min SDK:** 24 (Android 7.0)
- **Target SDK:** 36, **compile SDK:** 37
- **Version:** 4.10 (versionCode 15)
- **JVM:** 17
- **Player:** AndroidX Media3 / ExoPlayer (HLS, DASH, progressive MP4), Media3 `PlayerView` on a `TextureView` with Compose subtitles and gestures
- **Networking:** Ktor 3 + OkHttp 5 with DoH (Cloudflare/Google/AdGuard/NextDNS/Off), system DNS fallback on `Off`, DoH fail-closed
- **Storage:** `SharedPreferences` for ordinary settings, `EncryptedSharedPreferences` (AES-256-GCM / AES-256-SIV via Android Keystore) for tokens, cookies, credentials and other sensitive keys
- **Downloads:** in-process engine for HLS + foreground `dataSync` service (`DownloadService`) for plain MP4; resume/pause/cancel, offline library in `files/documents`, completion/failure notifications, partial-file validation and atomic index writes
- **Backend:** account/device/session/realtime/presence + playback conflict (same API as the other AnyFilm clients). Media is fetched directly by the device; only account/device/session data goes to the backend.

## Features

- Editorial Al Jazeera–style dark UI shared with the iOS client
- Providers: MovieBox (mobile BFF + web contract), AniFam (HLS), Internet Archive
- Browse, search, detail, seasons/episodes, watch history
- Player: subtitles with style/colour/background, double-tap ±10 s / play-pause, vertical swipe brightness (left) / volume (right), hold for 2× speed, adaptive HLS quality cap, playback speed 0.25×–4×
- Background download service + notifications (Android 13+ `POST_NOTIFICATIONS` prompt)
- Device identity (`Build.MODEL` / `"android"`), device switching and realtime stream take-over via the backend
- Edge-to-edge layout with `safeDrawing` insets, predictive back handling, rotation without Activity recreation, PiP-capable manifest

## Build locally

Requirements:

- JDK 17 (`JAVA_HOME`)
- Android SDK with platform `android-37.0` and build-tools `37.0.0` (`ANDROID_HOME` or `local.properties` with `sdk.dir=...`)

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-17'
$env:ANDROID_HOME = 'C:\path\to\android-sdk'
.\gradlew.bat :composeApp:assembleDebug :composeApp:testDebugUnitTest --console=plain
```

Outputs:

- APK: `composeApp/build/outputs/apk/debug/composeApp-debug.apk`
- Unit test report: `composeApp/build/reports/tests/testDebugUnitTest/index.html`

Release builds read signing configuration from an untracked `key.properties`
file (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) and stay unsigned
when it is absent. R8 is disabled for now; `composeApp/proguard-rules.pro`
holds keep rules for a future minified build.

## CI

`.github/workflows/android-build.yml` runs on `ubuntu-latest` (JDK 17, Android
SDK platform 37):
builds `:composeApp:assembleDebug`, runs `:composeApp:testDebugUnitTest`,
verifies the APK with `unzip`/`aapt2`, and uploads:

- `AnyFilm-Android-debug-apk`
- `AnyFilm-Android-test-report`

## Project layout

```
composeApp/src/commonMain/      shared UI, providers, backend client, download engine, player contracts
composeApp/src/androidMain/     Android host, ExoPlayer/PlayerView, storage, DoH/OkHttp, downloads service, resources
composeApp/src/androidUnitTest/ offline JVM tests for the Android port
gradle/libs.versions.toml       version catalog
```
