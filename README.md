# Android Video Editor (working name)

A personal Android video editor combining the best features of leading mobile editors. Offline, no watermark, no subscriptions. Built for the Samsung Galaxy S23 Ultra.

See [docs/SPEC.md](docs/SPEC.md) for the product spec and milestones.

## Install on the phone

1. On the phone, open the repository's **Releases** page and download `video-editor-latest.apk` from **Latest build**.
2. Open the file. If Android asks, allow your browser to install apps.
3. New builds install over the old one; projects are kept.

Builds from other branches are under **Actions** → the run → **Artifacts** (downloaded as a zip containing the APK).

## Build locally

Requires JDK 17+ and the Android SDK (platform 37.2).

```
./gradlew test assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`.

## Structure

- `core/model` — the timeline model (projects, tracks, clips, edits, undo/redo). Pure Kotlin, unit-tested.
- `app` — the Android app (Jetpack Compose UI).
