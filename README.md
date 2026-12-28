# Android Video Editor (working name)

A personal Android video editor combining the best features of leading mobile editors. Offline, no watermark, no subscriptions. Built for the Samsung Galaxy S23 Ultra.

See [docs/SPEC.md](docs/SPEC.md) for the product spec and milestones.

## What it does so far

- **Projects:** library with rename, duplicate, delete; auto-save; undo/redo.
- **Editing:** import videos and photos; split, trim (drag the clip edges), reorder, duplicate, delete; speed 0.25x–4x; photo duration; freeze frame; save a still to the Gallery.
- **Canvas:** 16:9, 9:16, 1:1, 4:5, 21:9; fit or fill per clip; blurred or coloured background.
- **Look:** 10 filters with strength; exposure, contrast, saturation, temperature, tint, highlights, shadows, vignette, sharpen; apply to all clips.
- **Text:** titles with fonts, size, colour, outline/shadow/box, alignment, position (drag on the preview), and in/out animations (fade, slide, pop, typewriter).
- **Audio:** add music or sound files on their own tracks; move, trim, split, volume, fade in/out; extract a clip's sound to its own track; per-clip volume and mute.
- **Timeline:** transitions at cuts (see the transitions library); clip motion with presets (zoom, pan, rotate) or custom start/end keyframes with easing; slip; markers and jump to next/previous cut or marker; snapping when moving text and audio; fade the whole video from/to black.
- **Sound:** voiceover recording at the playhead; mixer with per-track volume and mute; auto-ducking of other sound under voiceover.
- **Layers:** photo and sticker layers over the video (position, size, rotation, opacity, mask, chroma key); video picture-in-picture layers (experimental).
- **Colour:** import .cube LUTs (log-to-normal, film looks) per clip or layer.
- **Sound clean-up:** voice clarity, background-noise reduction, rumble cut, bass/treble boost, telephone.
- **Captions:** auto-captions from the video's speech and voiceover using the phone's on-device speech recogniser (offline); edit like any text; restyle all at once; save as .srt.
- **Reuse:** save a project as a template and start new projects from it with your own clips; imported fonts and LUTs are kept in a library for reuse.
- **Effects library:** 31 video effects in six groups (Motion, Retro, Glitch, Light, Colour, Frame) on their own timeline track, with search, favourites, strength and live previews rendered from your own footage. Transitions library with 16 transitions (Basic, Motion with whips and spins, Glitch).
- **CapCut-style essentials:** clip animations (in, out, combo), speed ramps (montage, hero, bullet, jump cut and more), text style library, voice effects (chipmunk, deep, robot, echo, megaphone), export presets for TikTok/Reels, YouTube, Instagram and WhatsApp.
- **Beat sync:** waveforms on audio tracks; finds the tempo and beats of your music, marks them, and fits clips so cuts land on the beat.
- **Smooth 4K/8K:** heavy clips get a light stand-in copy for the preview; export uses the originals.
- **Your work is safe:** every save keeps the previous one as a backup, and a damaged project falls back to it (or is kept and reported, never dropped); clips whose files were moved or deleted are flagged with a Relink button; edits are saved the moment the app goes to the background; export failures say what happened and what to try.
- **Export:** 720p to 4K, 24–60 fps, H.264 or HEVC (optionally keeping HDR), three quality levels; runs in the background with a progress notification; saved to Gallery › Movies › Video Editor.

Not yet: reverse playback, cross-dissolve and slide transitions (they need two clips on screen at once), blend modes, background removal, beat detection, proxy files — see the status section in the spec.

## Install on the phone

1. On the phone, open the repository's **Releases** page and download `video-editor-latest.apk` from **Latest build**.
2. Open the file. If Android asks, allow your browser to install apps.
3. New builds install over the old one; projects are kept.

The download is a shrunk, optimised build (about 5 MB). Builds you make locally with `assembleDebug` install as a separate app ("Video Editor" with a `.debug` id).

Builds from other branches are under **Actions** → the run → **Artifacts** (downloaded as a zip containing the APK).

## Build locally

Requires JDK 17+ and the Android SDK (platform 37.2).

```
./gradlew test assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`.

Screenshots of the main screens, rendered off-device with Robolectric, go to `app/build/screens/`:

```
./gradlew :app:testDebugUnitTest -Pscreenshots
```

## Structure

- `core/model` — the timeline model (projects, tracks, clips, edits, undo/redo). Pure Kotlin, unit-tested.
- `app` — the Android app (Jetpack Compose UI).
