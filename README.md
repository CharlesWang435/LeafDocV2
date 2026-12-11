<div align="center">

# LeafStudio

<sub>Formerly LeafDoc. LeafStudio is the name of both the lightbox and the Android app.</sub>

**A backlit leaf lightbox and Android app for calibrated, comparable leaf images**

A 3D-printed lightbox holds the phone and the leaf in the same position under the same light for every shot. The app captures with locked manual camera settings, calibrates colour against the lit diffuser, measures the leaf in millimetres, and can send the image to a cloud AI model for a disease assessment.

<img src="hardware/images/assembly-closed.webp" width="560" alt="CAD view of the LeafStudio lightbox, closed, with a phone clamped on the lid and the pull handle on the right"/>

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)](#requirements)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&logoColor=white)](#technology-stack)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](#technology-stack)
[![minSdk](https://img.shields.io/badge/minSdk-26-555)](#requirements)
[![targetSdk](https://img.shields.io/badge/targetSdk-36-555)](#requirements)
[![Status](https://img.shields.io/badge/Hardware-Proto%201-orange)](hardware/README.md)

</div>

---

## Overview

LeafStudio turns an Android phone into a repeatable leaf-imaging instrument for agronomic trials and plant pathology. The leaf lies on a backlit opal diffuser inside a closed box, so the phone photographs it in **transmittance**: light passing *through* the blade rather than reflecting off it. Interveinal chlorosis, water-soaked lesions and mesophyll damage that are ambiguous in an ordinary photo become clearly visible. Because the box fixes the distance, angle and light, images from different sessions, and from different phones, can be compared.

The app does the rest: manual exposure, focus and white balance; a capture workflow that tags every image with farmer, field, treatment, leaf number and GPS; lossless capture formats (TIFF, RAW/DNG); colour calibration against the diffuser; leaf area, length and width in mm; and optional AI diagnosis.

The goal is scientific records rather than snapshots: the geometry, metadata, formats and export paths are all chosen so images leaving the phone stay usable as data.

---

## The LeafStudio lightbox (Proto 1)

<div align="center">
<img src="hardware/images/light-box-led-plate.webp" width="380" alt="CAD view of the light box interior: LED plate with eleven COB strips under the diffuser frame"/>
<img src="hardware/images/clamp-lugs-shuttle.webp" width="380" alt="CAD view of the phone clamp on its cross-slot shuttle on the lid"/>
</div>

- **Backlit window:** 11 × 150 mm strips of 12 V COB LED (4000 K, CRI 90) about 23 mm under a 2 mm opal acrylic diffuser. The lit window is 145 × 135 mm; its known size gives the image scale.
- **Phone on the lid:** the phone lies face-up in a spring clamp on a cross-slot shuttle, camera looking straight down through a Ø19 mm hole centred over the window. Lens-to-diffuser distance is 142 mm, or 152/162/172 mm with the optional +10/+20 mm lid spacers for phones with narrower main cameras.
- **Opening the box:** pull the spring-loaded handle and the lid lifts straight up on parallelogram links; a push-push latch can hold it open. The box is clamped shut at rest.
- **Light only when it counts:** the LEDs run only when the power switch is on *and* the lid is closed (limit switch), which also keeps ambient light out of every capture.
- **Power:** currently a 9 V battery feeding 12 V boost converters. A 2026-12-10 test showed a fresh 9 V alkaline sags about 35 % in the first minute and flickers after about 5 minutes, so a 2S 18650 pack is being designed.
- **Build:** printed on a Bambu Lab P2S in black PLA-CF. Fusion CAD, print-ready STLs, the parts list and build notes are in [`hardware/`](hardware/README.md).

The app also works without the box (any backlit leaf, or handheld), but calibration and measurement need the lit window in frame.

<details>
<summary>Earlier enclosure</summary>

The first prototype was a handheld clamp with a backlit slot: the leaf was drawn through it and imaged in sections, which the app stitched into one strip. Multi-frame capture and stitching are still in the app for long leaves.

<div align="center">
<img src="images/leafdoc-revisions.webp" width="680" alt="Successive 3D-printed revisions of the earlier slot-clamp enclosure"/>
<br/>
<img src="images/leafdoc-stitched.webp" width="620" alt="A corn leaf reconstructed from six backlit frames into one continuous strip"/>
<br/><sub>Six backlit frames from the earlier enclosure, stitched into a single leaf</sub>
</div>
</details>

---

## Features

### Capture

- **Single or Multi-frame**, chosen with a switch above the shutter. Single (the default): capture, review, export, repeat. Multi-frame: several frames per leaf, saved un-stitched; stitching is an explicit action on the Results screen.
- **Manual camera:** ISO, shutter speed, white-balance presets, exposure compensation, focus modes (continuous, tap, macro, infinity, manual) and AF lock. Lock ISO, shutter and white balance for calibrated work.
- **Zoom-based lens selection** (0.6× to the phone's telephoto range) and a per-lens resolution picker, including full-sensor capture on phones that expose it.
- **Capture details** (farmer, field, treatment, leaf number) pre-filled from Settings, with saved pick lists, plus GPS on every session.

| Format | Lossless | Notes |
| --- | --- | --- |
| JPEG | No | Maximum quality; readable everywhere |
| PNG | Yes | Compressed, 8-bit |
| TIFF | Yes | Uncompressed master from a built-in encoder |
| RAW / DNG | Yes | Linear sensor data; best for calibration and measurement |

Android can't decode TIFF or DNG, so the app shows and analyses a JPEG proxy and exports the original byte-for-byte.

### Calibration and measurement

The bare diffuser around the leaf is a white reference in every photo. LeafStudio finds the lit window, fits the diffuser's brightness as a smooth surface (including under the leaf), and divides the image by it. The result is the leaf's **transmittance** per colour channel, which removes the phone's white balance, the LEDs' colour, uneven lighting and exposure, so two phones give the same numbers for the same leaf. The known window size gives **leaf area in mm²** and **length and width in mm**.

- **In the app:** Settings → LeafStudio lightbox → *Calibrate captures* (experimental, off by default). Each capture gets a pass/warn/fail QC chip and a calibrated copy on export.
- **On a computer:** [`tools/leafcal`](tools/leafcal/README.md) calibrates a folder of photos from any phone or camera app and writes a QC report.

### AI diagnosis

A pluggable provider interface, so the model is a setting rather than a build-time choice.

| Provider | Model configured in code |
| --- | --- |
| Google Gemini | `gemini-3.6-flash` (default) |
| Anthropic Claude | `claude-opus-5-5` |
| OpenAI | `gpt-6.1-terra` |

Four prompt templates (quick check, standard, detailed, research) share a corn-disease reference set and one JSON output contract, so results compare across providers. They are written for transmittance images. Every analysis returns a health score, a primary diagnosis with confidence, per-disease probabilities and recommendations. Requests keep running if you leave the Results screen.

### Review and export

- **Overview dashboard:** sessions, frames, captures today, diagnosed vs pending, healthy vs issues, fields covered, storage used.
- **Gallery and Results:** thumbnails with diagnosis status; per-session hero image, summary, diagnosis and frames.
- **Export** to `Pictures/LeafStudio` (or Documents/Downloads) as JPEG, PNG or TIFF; TIFF and DNG masters are byte-copied.

<div align="center">
<table>
  <tr>
    <td align="center"><img src="images/leafdoc-app-capture.webp" width="200"/><br/><b>Capture</b></td>
    <td align="center"><img src="images/leafdoc-app-frames.webp" width="200"/><br/><b>Results and frames</b></td>
    <td align="center"><img src="images/leafdoc-app-ai.webp" width="200"/><br/><b>AI diagnosis</b></td>
  </tr>
</table>
<sub>Screenshots are from an earlier version of the app; the current camera layout is sparser.</sub>
</div>

---

## Requirements

- Android Studio (bundled JDK 17) and an Android phone running Android 8.0 (API 26) or later.
- JDK 17 on `JAVA_HOME` if building from the command line.
- AI provider API keys only if you want diagnosis. The app builds and runs without them.
- Python 3.10+ for `tools/leafcal`.

## Getting started

### 1. Configure API keys (optional)

Copy `local.properties.example` to `local.properties` and add the keys you want. `local.properties` is git-ignored.

```properties
GEMINI_API_KEY=your_gemini_key_here
CLAUDE_API_KEY=your_anthropic_key_here
CHATGPT_API_KEY=your_openai_key_here
```

Keys reach the app through `BuildConfig`. Get them from [Google AI Studio](https://aistudio.google.com/apikey), the [Anthropic Console](https://console.anthropic.com/) or the [OpenAI Platform](https://platform.openai.com/). See [AI_PROVIDERS_SETUP.md](AI_PROVIDERS_SETUP.md).

### 2. Build and run

```bash
./gradlew assembleDebug     # Debug APK (installs as "LeafStudio", package com.leafdoc.app.studio)
./gradlew installDebug      # Build and install on a connected phone
./gradlew assembleRelease   # Release build (minify + resource shrinking)
./gradlew test              # JVM unit tests
```

On Windows, use `gradlew.bat`.

---

## Architecture

MVVM with Jetpack Compose, Hilt, Room, and Kotlin coroutines and Flow. The package is still `com.leafdoc.app` so installed apps keep updating.

```
com.leafdoc.app/
├── camera/        # ProCameraController (CameraX + Camera2), HighResCaptureEngine, FrameAnalyzer
├── calibration/   # LeafCalibrator, DngReader, ImageOps (in-app port of leafcal)
├── stitching/     # SimpleStitcher, MidribAligner
├── data/
│   ├── model/     # Room entities, capture and camera enums
│   ├── local/     # Room database, DAOs, migrations
│   ├── remote/ai/ # AiProvider interface, providers, prompt library
│   ├── repository/# Session, image, diagnosis and calibration repositories
│   └── preferences/# DataStore settings and saved pick lists
├── di/            # Hilt modules
├── ui/            # Compose screens: camera, gallery, results, dashboard, settings
├── navigation/    # Compose Navigation graph
└── util/          # TIFF encoder, location
```

A `LeafSession` owns one or more `LeafSegment` rows (cascade delete). Every Room schema change ships with a migration; destructive migration is off so field data is never silently dropped. Multi-provider design notes: [ARCHITECTURE_MULTI_PROVIDER_AI.md](ARCHITECTURE_MULTI_PROVIDER_AI.md).

## Technology stack

| Area | Libraries |
| --- | --- |
| Language and UI | Kotlin 2.5.0, Jetpack Compose (BOM 2026.12.00), Material 3 |
| Architecture | MVVM, Hilt 2.60.1, Navigation Compose, Coroutines 1.11, Flow |
| Camera | CameraX 1.7.0, Camera2 interop |
| Persistence | Room 2.8.5, DataStore Preferences 1.3.0 |
| Networking | OkHttp 4.12 + Gson 2.15; all AI providers use their REST APIs directly |
| Media and utilities | Coil 2.7, AndroidX ExifInterface, Play Services Location, Timber |
| Build | AGP 9.5.3 (built-in Kotlin), Gradle 9.9.3, KSP 2.3.14, JDK 17, compile SDK 37, target SDK 36, min SDK 26 |
| Desktop tools | Python 3, NumPy, OpenCV (`tools/leafcal`) |

---

## Repository layout

| Path | What it is |
| --- | --- |
| `app/` | The LeafStudio Android app |
| `hardware/` | Lightbox CAD, STLs, parts list and build notes |
| `tools/leafcal/` | Desktop batch calibration |
| `docs/PROJECT_RECORDS.md` | Where project information lives (GitHub vs Notion), versioning and data rules |

## Permissions

| Permission | Purpose |
| --- | --- |
| `CAMERA` | Image capture |
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | GPS tagging of sessions |
| `READ_MEDIA_IMAGES`, scoped legacy storage | Exporting images to the shared gallery |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Cloud AI diagnosis requests |

## Data handling

Images and metadata stay on the phone; there is no LeafStudio server. When you start an AI diagnosis, that image (as a JPEG, downscaled if the provider requires), the prompt and, if present, the session's GPS coordinates are sent to the provider you chose. Nothing leaves the phone otherwise. Check your provider's privacy terms before using it with sensitive trial data.

## Known limitations

- **9 V battery:** the light dims and then flickers within minutes, which breaks calibration. Use a fresh battery and calibrate each session until the 18650 pack is built.
- **In-app calibration is experimental** and off by default; `tools/leafcal` is the reference implementation.
- **Diagnosis prompts are corn-specific.**
- **Full-sensor 50/200 MP capture** needs the phone to expose Camera2's maximum-resolution stream map; many manufacturers lock it, and capture then falls back to the standard ~12 MP.
- **The RAW toggle resets** when you leave the camera screen; check it before a calibrated session.
- **Focus peaking and zebra** toggles exist in Settings but their overlays are not drawn yet.

## Troubleshooting

| Symptom | Resolution |
| --- | --- |
| `Unable to locate a Java Runtime` from `./gradlew` | Point `JAVA_HOME` at a JDK 17; Android Studio's bundled JBR works. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` on `installDebug` | A build signed with a different debug keystore is installed. Uninstall that package (debug builds are `com.leafdoc.app.studio`) and reinstall. In-app sessions are lost; exported gallery files are not. |
| A provider shows "NOT CONFIGURED" in Settings | Its key is missing from `local.properties`. Add it and rebuild. |
| Calibration QC says the diffuser is overexposed | Lower the exposure about 1 EV (faster shutter or lower ISO) and retake. |

## License

No license has been declared. Until a `LICENSE` file is added, default copyright applies and the code carries no grant of reuse.
