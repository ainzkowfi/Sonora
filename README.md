# Sonora

An offline-first, ad-free local lossless music player for Android 13+ built in 100% Native Kotlin, Jetpack Compose, AndroidX Media3, and AGSL Liquid Glass shaders.

## Features

- **Lossless Audio Engine:** Powered by AndroidX Media3 `1.9.0` with `media3-ffmpeg-decoder` supporting `FLAC`, `ALAC`, `WAV`, `AIFF`, `APE`, `WV`, `OGG`, `Opus`, `AAC`, and `MP3`, with gapless playback and hardware audio offload.
- **Liquid Glass UI & 120Hz/144Hz Physics:** Real-time AGSL refraction and chromatic aberration (`PrismalAGSL`) with draggable spring-physics navigation tabs and a morphing mini-player sheet.
- **Listening Stats (Home):** Tracks total listening duration, play counts (>15s playback threshold), favorite artist, most played tracks, and recently played tracks in Room.
- **Library Browser:** Switch between `Songs`, `Artists`, `Albums`, and `Folders` with 300ms debounced search, flexible sorting (`Title`, `Artist`, `Recently Added`, `Most Played`), and an interactive A–Z index rail.
- **Lyrics & Hardware DSP:** Automatic sidecar `.lrc` and embedded lyrics loader alongside a multi-band hardware `Equalizer` + `BassBoost`.
- **OriginOS / Android 15 Friendly:** Notification & lock-screen media controls, downscaled `512x512` artwork metadata, hidden folders management, local storage rescan, and unrestricted battery helper.

## Tech Stack

- **Language & UI:** Kotlin 2.0+, Jetpack Compose (Material 3, pure `#000000` OLED canvas)
- **Audio & DSP:** AndroidX Media3 `1.9.0`, `org.jellyfin.media3:media3-ffmpeg-decoder`, `Equalizer` / `BassBoost`
- **Shaders:** `com.github.styropyr0:PrismalAGSL:1.0.0` (AGSL `RuntimeShader`)
- **Persistence & Imaging:** Room + KSP, Coil Compose

## Requirements

- **Min SDK:** 33 (Android 13+, required for AGSL `RuntimeShader`)
- **Target SDK:** 35
- **JDK:** 21
- **Gradle:** 9.3.1

## Building Locally

```bash
gradle :app:assembleDebug
```

For a release build:

```bash
gradle :app:assembleRelease
```

## GitHub Actions APK Releases

The repository includes [`.github/workflows/build-release-apk.yml`](.github/workflows/build-release-apk.yml) to compile and publish raw `.apk` files directly to GitHub Releases (without `.zip` wrapping).

- **Manual Build:** Open **Actions -> Build Release APK -> Run workflow** and choose `release` or `debug`.
- **Tag Release:** Push a tag matching `v*` (for example, `v1.0.0`).
- **Signing Secrets (Optional):** Configure `KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_ALIAS` (set to `upload` to match `app/build.gradle.kts`), and `KEY_PASSWORD` in **Settings -> Secrets and variables -> Actions**. If omitted, the workflow generates a temporary CI keystore automatically so the Release APK remains installable.
