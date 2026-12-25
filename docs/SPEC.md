# Product Spec — Android Video Editor (working name)

Status: draft v0.1 · Personal use · Target device: Samsung Galaxy S23 Ultra

## 1. Goals

One Android app that combines the strongest features of the leading mobile editors, for personal use.

- No accounts, ads, subscriptions, watermarks or cloud dependency. Everything works offline.
- Non-destructive: original files are never modified. Projects only reference them.
- Tuned for one flagship device (S23 Ultra: Snapdragon 8 Gen 2, 12 GB RAM, 4K/8K capture, HDR10+), so we can favour quality over low-end compatibility.

### Out of scope

- Stabilisation
- Motion graphics / animation authoring
- Payment, licensing tiers, store listing, telemetry
- iOS or desktop versions

## 2. What we learn from each app

We take features and workflow ideas. We do not copy names, UI design, icons, templates or bundled assets.

| App | Lessons we apply |
|---|---|
| CapCut | One-tap auto-captions with editable styles; beat markers for cutting to music; aspect-ratio presets for social formats; reusable templates |
| VN | Clean multi-track timeline; keyframes that are easy to add and nudge; speed curves; LUT support; no watermark |
| LumaFusion | Frame-accurate trimming (ripple, roll, slip); real audio mixing (per-clip volume, fades, ducking, track levels); project library; detailed export settings |
| PowerDirector | Chroma key with spill control; export quality options |
| KineMaster | Layers (picture-in-picture, images, text, stickers); blending modes; adding assets inside the editor |
| InShot | Very fast path for simple jobs (trim, music, text, resize, export in under a minute); canvas background options (blur, colour) |
| YouCut | Stays light and responsive; no clutter |
| Google Photos | Quick trim from the project screen; originals are never touched |

## 3. Feature list

Priority: **P1** = MVP, **P2** = timeline depth, **P3** = effects, **P4** = AI, **P5** = templates and library.

### 3.1 Projects and media
- P1 Project library: create, rename, duplicate, delete; thumbnail and duration
- P1 Import video, images and audio from the device (Android photo picker and file picker)
- P1 Auto-save with undo/redo history
- P2 Proxy files for 4K/8K sources so preview stays smooth
- P5 Save a project as a reusable template

### 3.2 Timeline and editing
- P1 Main video track: trim, split, delete, reorder, duplicate
- P1 Canvas / aspect ratio: 16:9, 9:16, 1:1, 4:5, 21:9; fit, fill, or blurred / colour background
- P1 Constant speed (0.25x–4x), reverse
- P1 Freeze frame, extract still
- P2 Multiple tracks: video overlays, images, text, audio
- P2 Ripple, roll and slip trims; snapping; magnetic main track
- P2 Keyframes for position, scale, rotation, opacity, volume; easing (linear, ease in/out)
- P2 Speed curves (presets plus custom)
- P2 Transitions: cut, cross-dissolve, dip to black/white, slide, wipe, zoom
- P2 Markers (manual, and beat markers from audio)

### 3.3 Text and captions
- P1 Text overlays: font, size, colour, outline, shadow, background box, position
- P1 Simple text animations: fade, slide, pop (in/out only; not motion graphics)
- P4 Auto-captions from speech, on the phone: word timing, editable text, styles, burn-in or export as .srt

### 3.4 Audio
- P1 Add music and sound from the user's own files; trim; volume; fade in/out
- P1 Mute or detach audio from a video clip
- P2 Voiceover recording on the timeline
- P2 Track mixer: per-track volume, mute, solo
- P2 Auto-ducking (music lowers under speech)
- P3 Basic audio effects: noise reduction, EQ presets, normalise

### 3.5 Visual effects
- P1 Filters (a set of built-in looks) and basic adjustments: exposure, contrast, saturation, temperature, tint, highlights, shadows, vignette, sharpen
- P3 Import .cube LUTs; intensity slider
- P3 Chroma key: colour picker, tolerance, softness, spill suppression
- P3 Blending modes for overlays: multiply, screen, overlay, add, darken, lighten, soft light
- P3 Masks: rectangle, ellipse, linear; feather; invert
- P4 Background removal for people (segmentation), with replace / blur background

### 3.6 Export
- P1 Resolution: 720p, 1080p, 1440p, 4K; frame rate: 24, 25, 30, 50, 60
- P1 Codec: H.264 or HEVC; quality presets plus custom bitrate
- P1 Export in the background with progress and cancel; save to the Gallery (Movies/<app name>)
- P2 Export a single frame as an image; export audio only
- P3 HDR (10-bit HEVC) export when the sources are HDR

## 4. Architecture

### 4.1 Stack
- Kotlin, Jetpack Compose (Material 3), single-activity app
- Media3 (`transformer`, `effect`, `exoplayer`) for preview and export
  - `Composition` / `EditedMediaItemSequence` for the timeline
  - `CompositionPlayer` for preview (experimental API; see risks)
  - GPU effects as custom `GlShaderProgram`s (chroma key, blends, LUTs, adjustments)
- Kotlin Coroutines and Flow; Hilt for dependency injection
- Projects stored as versioned JSON files in app storage (kotlinx.serialization), one file per project; the library lists those files
- On-device AI: whisper.cpp (MIT licence) for captions; MediaPipe (Apache 2.0) for person segmentation
- FFmpeg only if Media3 can't do something, using an LGPL build

### 4.2 Modules

Modules are added as each milestone needs them. M0 has `app` and `core/model`.

```
app/                 Navigation, theme, DI wiring
core/model/          Pure Kotlin timeline model: Project, Track, Clip, Keyframe, Effect (fully unit-tested)
core/engine/         Model -> Media3 Composition mapping; preview player; export service
core/effects/        GL shader effects (adjustments, LUT, chroma key, blends, masks, transitions)
core/media/          Import, thumbnails, waveforms, proxy generation, media permissions
core/ai/             Captions (whisper.cpp via JNI) and segmentation (MediaPipe)
feature/library/     Project list screen
feature/editor/      Editor screen: preview, timeline, tool panels
feature/export/      Export settings and progress
```

### 4.3 Key design rules
- **The timeline model is the single source of truth.** The UI edits the model; the engine rebuilds the Media3 `Composition` from it. Undo/redo snapshots the model.
- **Time is stored in microseconds as `Long`** everywhere, to avoid rounding drift.
- **Non-destructive:** media is referenced by content URI with persisted read permission; a missing file is flagged in the UI, not fatal.
- **Effects are data.** Each effect is a serialisable description mapped to a shader at render time, so preview and export always match.

### 4.4 Device settings
- `minSdk` 33 (Android 13), `targetSdk` latest stable. The S23 Ultra runs a newer version; no need to support older phones.
- Preview runs at reduced resolution with full-quality export; 4K/8K sources use proxies.

## 5. Build, delivery and testing
- GitHub repository holds all code and this spec.
- GitHub Actions runs the tests and builds a debug APK on every push. Builds of `main` are also published to the `latest` release, so the APK can be downloaded straight to the phone and installed (allow installs from the browser when Android asks).
- Debug builds are signed with a fixed key kept in the repository, so each new build installs over the previous one without losing projects.
- Unit tests for the timeline model and the model → composition mapping run in CI.
- Manual testing on the S23 Ultra after each milestone, using a fixed set of test clips (4K60 HEVC, 1080p30 H.264, HDR10+, portrait, a voice clip, a music track).

## 6. Milestones

| # | Milestone | Done when |
|---|---|---|
| M0 | Project skeleton | App installs from a CI-built APK and opens an empty project library |
| M1 | Engine core | Import clips, trim/split/reorder on one track, smooth preview, export 1080p/4K to Gallery |
| M2 | MVP (P1) | All P1 features working; a full short edit can be made end-to-end |
| M3 | Timeline depth (P2) | Multi-track, keyframes, transitions, speed curves, voiceover, mixer |
| M4 | Effects (P3) | LUTs, chroma key, blends, masks, audio effects, HDR export |
| M5 | AI (P4) | Auto-captions and people background removal, offline |
| M6 | Templates and library (P5) | Save/reuse templates; in-app asset manager for own fonts, LUTs, stickers, music |

## 7. Status

| Area | State |
|---|---|
| M0–M6 | Done, except the items below |
| Redesign | Done (see DESIGN.md) |
| Effects and transitions libraries | 31 effects, 16 transitions, previews from your footage, favourites |
| CapCut-style essentials | Clip animations, speed ramps, text styles, voice effects, export presets |
| Beat sync | Waveforms, tempo and beat detection, fit clips to beats |
| Performance | 5 MB release build; stand-in copies for 4K/8K preview |
| Testing support | Off-device screenshots; crash report with Share on next launch |
| Not done | Cross-dissolve/slide transitions (need two clips on screen at once), reverse playback, blend modes, background removal |

Nothing has been run on a phone yet; every feature compiles and passes unit tests, but needs checking on the S23 Ultra.

## 8. Risks
- **`CompositionPlayer` maturity.** Media3's multi-track preview API is still marked experimental. If it falls short, we write our own GL preview renderer that reuses the same effect shaders. This is the biggest technical risk and is tested first in M1.
- **8K and HDR sources** are heavy. Proxies and tone-mapping address this; we test early.
- **Caption accuracy and speed.** whisper.cpp model size trades accuracy against speed; start with the small multilingual model and measure on the S23 Ultra.
- **Licences.** Every library, model, font and bundled asset is recorded in `docs/LICENSES.md` before it ships. No copyrighted music or fonts are bundled; the user imports their own.
