# FloatTube 🎈

FloatTube is a lightweight native Android application that plays YouTube videos and playlists in a floating overlay window on top of other apps.

## Features
- **Floating Overlay Window**: Watch videos while using other apps.
- **YouTube IFrame API Integration**: Fully compliant with YouTube terms of service.
- **Controls & Ghost Mode**: Drag, resize (`−` / `+`), toggle semi-transparent ghost mode (`◐`), minimize to bubble (`▼`), or close (`✕`).
- **Supports Multiple Link Formats**: Standard YouTube URLs, Shorts, Live streams, embed links, 11-character video IDs, and Playlists (`list=`).
- **Share Intent Support**: Share links directly from YouTube or web browsers into FloatTube.
- **Recent History**: Maintains recent playback history with one-tap re-play.

## Build with GitHub Actions
This repository includes a GitHub Action workflow ([.github/workflows/build-apk.yml](.github/workflows/build-apk.yml)) that automatically compiles the debug APK on every push. You can download the latest APK artifact directly from the **Actions** tab on GitHub.

## Local Build
- Requires JDK 17 & Android SDK (Target 34 / Min 24)
```bash
./gradlew assembleDebug
```
The APK will be generated at `app/build/outputs/apk/debug/app-debug.apk`.
