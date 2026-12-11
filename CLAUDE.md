# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project records (follow on every task)

Rules live in [`docs/PROJECT_RECORDS.md`](docs/PROJECT_RECORDS.md). In short:
- **Name:** the product (lightbox and app) is **LeafStudio**; "LeafDoc" is the former app name, kept only for the repo, package ID `com.leafdoc.app` and the ECE570 project.
- **One home per kind of information.** GitHub: code, CAD/STLs, scripts, build docs, commit history. Notion hub "LeafDoc & LeafStudio": status, decisions, test results, tasks. Link across; never keep a second copy.
- **Tasks only in the Notion Tasks database** (no GitHub Issues, no TODO lists in READMEs). New follow-ups found while working become Notion tasks.
- **After finishing a piece of work:** commit + push to `main` (no AI attribution), then update Notion: a results page for any test, a design-history line for any decision, task status, and the hub's "Status at a glance" if the plan changed. Update README / user manual when user-visible behaviour changes.
- **Tags** for anything that leaves the bench: `proto1-ship-YYYY-MM-DD` when units ship, `app-vX.Y` for app releases; record the tag on the Notion hub. Ask Charles before pushing a tag.
- **No raw data in Git** (photos, DNGs, test captures): cloud drive `LeafStudio data/<date> <test>/`, linked from Notion. The `.githooks/pre-commit` guard blocks raw files and files over 25 MB; it's enabled with `git config core.hooksPath .githooks`. Never bypass it with `--no-verify`.
- Light-stability test tooling: `tools/lightbox_tests/` (adb-driven capture + analysis).

## Build Commands

```bash
./gradlew assembleDebug          # Build debug APK
./gradlew installDebug           # Build + install on a connected device
./gradlew assembleRelease        # Build release APK (minify + shrink on)
./gradlew test                   # Run JVM unit tests
./gradlew test --tests "com.leafdoc.app.ExampleTest"   # Single test class
./gradlew clean
```

**Environment gotchas (important):**
- Requires **JDK 17**. If `./gradlew` fails with "Unable to locate a Java Runtime", set `JAVA_HOME` to a JDK 17 — Android Studio's bundled JBR works (`.../Android Studio.app/Contents/jbr/Contents/Home` on macOS). There may be no JDK on `PATH`.
- This project originated on Windows; the Unix `gradlew` script was once missing and has been regenerated. Both `gradlew` and `gradlew.bat` are committed.
- `installDebug` fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` if a build signed by a **different debug keystore** is already on the device. Fix: `adb uninstall com.leafdoc.app` (wipes in-app sessions, not exported gallery files), then reinstall.
- API keys live in `local.properties` (git-ignored) and are exposed via `BuildConfig` — see [Configuration](#configuration). The app builds and runs without them; only AI diagnosis needs them.

## What the app is

LeafDoc is a **field scientific-imaging tool**: a pro manual camera (CameraX + Camera2) for capturing leaf/specimen images with structured metadata + GPS, optional panorama stitching, and **cloud AI disease diagnosis**. **MVVM + Jetpack Compose + Hilt + Room.** Compile SDK 37, target SDK 36 (Play minimum), min SDK 26. AGP 9 with built-in Kotlin: do not re-add the `org.jetbrains.kotlin.android` plugin.

## Architecture & Key Flows

```
com.leafdoc.app/
├── camera/        # ProCameraController (CameraX+Camera2), HighResCaptureEngine (Camera2 max-res/RAW), FrameAnalyzer
├── stitching/     # SimpleStitcher, MidribAligner, StitchResult (used by Results → Stitch Frames)
├── data/
│   ├── model/     # Room entities (LeafSession, LeafSegment) + enums (CameraSettings, CaptureFormat, FocusMode, ...)
│   ├── local/     # LeafDocDatabase (+ migrations), DAOs, Converters
│   ├── remote/ai/ # AiProvider interface + Gemini/Claude/ChatGpt providers, AiProviderFactory, prompts/
│   ├── repository/# LeafSessionRepository, ImageRepository, DiagnosisRepository
│   └── preferences/# UserPreferencesManager (DataStore)
├── di/            # Hilt modules (AppModule, AiModule, NetworkModule, DatabaseModule)
├── ui/            # camera/, gallery/, results/, dashboard/, settings/, components/, theme/
├── navigation/    # NavGraph (Compose Navigation)
└── util/          # TiffWriter, LocationManager
```

### Capture pipeline — two workflows, chosen with the Single / Multi-frame switch above the shutter

The pipeline is **frames-first**: stitching is optional, not the default. There is no start dialog: the shutter is live as soon as the camera opens. Capture details (Farmer/Field/Treatment/Leaf, pre-filled from Settings defaults) are edited via the "Leaf N ✎" chip at the top, which expands into `SimpleMetadataBar`; both modes use the `simple*` fields.

- **Single** (`simpleMode = true`, the default home state): capture **one** image → review (`SimpleReviewOverlay`) → Export saves a single-segment session **and** exports to the device gallery → returns to live camera. Driven by `CameraViewModel.onSimpleCaptured / exportSimpleCapture`. Crop overlay is hidden/not applied in Single.
- **Multi-frame** (`setSingleMode(false)`): the first shutter press calls `ensureSessionStarted()` (creates the session from the capture details), then N frames (`onImageCaptured`) → ✓ → `finishSessionFramesOnly()` saves them un-stitched (default). The mode switch is locked while a session is active. Stitching is an **opt-in** action from the Results screen ("Stitch Frames" card → `ResultsViewModel.prepareForAlignment → confirmAlignment`). The camera has no stitch-on-finish path.

A `LeafSession` with `stitchedImagePath == null` is a frames-only session; gallery/results fall back to the first segment (its displayable proxy) for the cover image.

### Capture: `ProCameraController` + `HighResCaptureEngine`

- **Standard capture** uses CameraX `ImageCapture` (JPEG from sensor) → decoded to a `Bitmap` → re-encoded to the chosen `CaptureFormat` by `ImageRepository`. The original bitmap is recycled after use (watch for leaks if you add capture paths).
- **Lens selection is zoom-ratio based**, not camera-ID based. Modern phones fuse ultra-wide/main/tele behind one logical camera; the UI exposes a zoom selector (`cameraControl.setZoomRatio`, 0.6×–N×). The old camera-ID `LensSelector` was removed.
- **Resolution**: per-lens sizes on `LensInfo`; capture uses `ResolutionSelector`. Selecting a `maxResSizes` entry routes capture to `HighResCaptureEngine`, which unbinds CameraX, opens the device with Camera2 `SENSOR_PIXEL_MODE = MAXIMUM_RESOLUTION`, writes the JPEG straight to a file (no giant bitmap), then re-binds CameraX. Gated on the **maximum-resolution stream map existing**, NOT the `ULTRA_HIGH_RESOLUTION_SENSOR` capability flag (Samsung leaves that unset). Many devices (incl. Samsung flagships) vendor-lock 50/200MP away from third-party apps — capture then falls back to the standard ~12MP.
- **Focus** (`FocusMode`): Continuous / Single(tap) / Macro / Infinity / Manual, plus tap-to-focus (with on-screen ring) and AF-lock (`setAfLocked` → `FocusMeteringAction.disableAutoCancel`).
- **Preview**: `PreviewView` is set to `ImplementationMode.COMPATIBLE` (TextureView). **Do not revert to SurfaceView** — it caused persistent black screens through Compose navigation transitions. `FIT_CENTER` scale gives a WYSIWYG (letterboxed) preview; `CameraViewModel.cropBitmap` maps crop-rect fractions assuming FIT_CENTER (changing scaleType breaks crop mapping).

### Capture formats (`CaptureFormat`)

| Format | In-app behavior |
| --- | --- |
| JPEG / PNG | Decodable by Android → render & AI-diagnose directly |
| **TIFF** | Lossless via hand-written `util/TiffWriter` (no dependency). Android **cannot decode TIFF**, so the app generates a ~1024px JPEG **proxy** for preview/AI; export **byte-copies** the TIFF losslessly. |
| RAW/DNG | Camera2 `RAW_SENSOR` + `DngCreator`; companion JPEG is the in-app segment, DNG saved to the shared gallery. |

When adding display/AI code, route TIFF/DNG through the JPEG proxy (`ResultsScreen.displayPath()` / `ResultsViewModel.decodablePath()`). Export uses `ImageRepository.exportRawBytes` and must route by directory: **MediaStore.Images allows only Pictures/DCIM; MediaStore.Files allows only Download/Documents** (don't put a Pictures path in the Files collection).

### Database (`LeafDocDatabase`)

- **Version 3.** Entities: `LeafSession` 1→N `LeafSegment` (CASCADE). Migrations in `ALL_MIGRATIONS`: v1→v2 added `frameLabel`; **v2→v3 added `treatment`**. Destructive migration is intentionally OFF — add a `Migration` for every schema change.
- Completing a session: `completeSession(id, stitchedPath)` (stitched) or `completeSessionWithoutStitch(id)` (frames-only).

### AI diagnosis

`AiProvider` strategy interface → `GeminiAiProvider` (gemini-3.6-flash via the REST API — no Gemini SDK — thinkingLevel `LOW` plus output-token headroom, default), `ClaudeAiProvider` (claude-opus-5-5: thinking always on — `disabled` is a 400 — so effort `medium` and max_tokens >= 16000; no `temperature`; server-side refusal `fallbacks: "default"`), `ChatGptAiProvider` (gpt-6.1-terra, a reasoning model: `max_completion_tokens` >= 16000, `reasoning_effort` low, JSON mode, no `temperature`), selected via `AiProviderFactory`. `DiagnosisRepository.analyzeLeaf(imagePath, ...)` takes an arbitrary path (per-frame diagnosis works). `PromptLibrary` has 4 templates (quick_check / standard_analysis / detailed_diagnosis / research_mode) sharing a corn-disease DB and a common JSON output contract; all return a unified `DiagnosisDisplay`.

Reliability rules: `analyzeLeaf` runs on the `@ApplicationScope` coroutine scope (`di/CoroutinesModule`) so leaving Results doesn't abort a request — the UI derives "analyzing" from `session.diagnosisStatus`. It fails fast when offline. Status transitions use `updateDiagnosisStatus` (status only) so a failed re-analysis restores COMPLETED and keeps the previous result; `LeafDocApplication` resets stale UPLOADING/PROCESSING at startup. All three providers call their REST APIs with OkHttp and use `Call.await()` + `retryWithBackoff` (`data/remote/ai/OkHttpExt.kt`); request time is capped by the shared client's `callTimeout`. They must rethrow `CancellationException`.

### Preferences (`UserPreferencesManager`, DataStore)

Persists `CameraSettings` (incl. `captureFormat`, `focusMode`), export settings, midrib/crop toggles, AI provider/prompt, and **user-managed pick lists** (`farmerIdOptions`, `fieldIdOptions`, `treatmentOptions`) surfaced as combo fields at capture and managed in Settings → "Saved Lists".

## UI conventions

- Theme lives in `ui/theme/`: full brand-seeded M3 light/dark schemes (`Color.kt`), semantic `MaterialTheme.statusColors` (healthy/warning/issue/info/pending — use these, never raw `Color.Green/Red`), `LeafShapes`, `NumericStyle` (tabular figures). Dynamic color stays off by default.
- Leaf-green accent for camera controls is `LeafAccent = Color(0xFF60AD5E)` in `ui/theme/Color.kt` (don't use cyan). The camera is wrapped in `CameraDarkTheme` (always dark).
- Shared components in `ui/components/`: `DiagnosisStatusChip`/`StatusChip`, `Modifier.shimmer()` skeletons, `EmptyState`, `rememberLeafHaptics`.
- Collect flows with `collectAsStateWithLifecycle()`. Screen-scoped flows use `WhileSubscribed(5_000)`; start list/stat flows as a Loading/`null` state, not empty, so screens show skeletons instead of flashing "empty".
- Gallery reads sessions + cover image in one Room query (`SessionWithCover` projection — not an entity, no schema change).
- Navigation: shared-axis slide+fade between screens, **fade only on the Camera route** (TextureView). Back callbacks use `dropUnlessResumed`.
- Gallery/Results/Settings use a `SnackbarHost` for feedback; the camera screen (no Scaffold) shows transient messages/errors as animated auto-dismissing banners. Back on the camera unwinds Simple review → Simple mode → session (with a discard confirmation).
- Builds/adb must run in the user's Terminal panel (Claude's sandboxed shell can't run Gradle); see memory notes.
- Camera layout (kept deliberately sparse): top bar = Overview (left), details chip or frame count (center), Settings (right). Zoom pills and the Single/Multi-frame switch sit above the shutter. Resolution, RAW, Focus and "Crop/guide" live in the camera-controls panel (bottom-right Tune button) above the ISO/SS/WB strip. Crop handles show only while the Crop/guide tools are open; otherwise a thin frame. Grid/histogram default off; specialist settings are under Settings → Advanced. Gallery is bottom-left; it becomes Undo/Cancel during a multi-frame session.
- Results: hero image, one-line session summary, diagnosis, frames. Export is the top-bar download icon; Share / Session details (bottom sheet) / Delete are in the ⋮ menu.

## Configuration

API keys are read from `local.properties` into `BuildConfig`:
```properties
GEMINI_API_KEY=...
CLAUDE_API_KEY=...
CHATGPT_API_KEY=...
```
Keys: [Google AI Studio](https://aistudio.google.com/apikey), [Anthropic Console](https://console.anthropic.com/), [OpenAI Platform](https://platform.openai.com/).

## Logging

Timber. Full logging in debug; WARN/ERROR only in release. Initialized in `LeafDocApplication`.
