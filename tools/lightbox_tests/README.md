# Lightbox light-stability test

Measures how the LeafStudio light changes over time (battery sag, flicker, colour drift) by having a PC drive the LeafStudio app over USB and photograph the empty, lit box at a fixed interval. Used for the 2026-12-10 9 V battery test; rerun it for every new power supply.

## Pass target

Under **1 % brightness change per 20 s** and **no banding (flicker)** for a full session. Above that, one blank (empty-box) frame per session can't correct the light.

## Setup

- Phone on USB with USB debugging; `adb devices` lists it. Python 3 with `numpy`, `opencv-python` (and `matplotlib` for the plot).
- LeafStudio app open on the camera, **Single** mode, with **ISO, shutter and white balance set manually** (e.g. ISO 100, 1/2000 s, Fluorescent) and **RAW on**. Check that the empty diffuser isn't clipped. Turn **Settings → Calibrate captures off** for the run (it slows each export by about a minute) and back on afterwards. RAW resets when you leave the camera screen, so check it again after visiting Settings.
- Empty box, lid closed, phone clamped so it can't move.

## Run

```powershell
python tools/lightbox_tests/auto_capture.py "D:\LeafStudio data\2026-12-20 18650 run 1" --interval 10 --hours 1 --stop-frac 0.03
```

Start it with the light off, then switch the light on: dark frames before switch-on are skipped and the first lit frame becomes 100 %. Each cycle taps Capture → Export over adb, pulls the new files from `Pictures/LeafStudio`, and re-analyses in the background. It stops at `--hours`, after 6 shots below `--stop-frac` of the first frame, or after 5 failed shots. It turns on USB stay-awake during the run and restores it at the end (if stopped with Ctrl+C or killed, check `adb shell settings get global stay_on_while_plugged_in`).

## Analyse and plot

```powershell
python tools/lightbox_tests/battery_dimming.py "<run folder>" --kind dng
python tools/lightbox_tests/plot_brightness.py "<run folder>" "18650 pack, run 1"
```

`analysis_dng/` gets `metrics.csv` (per shot: brightness vs first frame, R/G/B, B/G and R/G, P5/P95 uniformity, % clipped, banding score), `summary.txt` (time to 90/80/50 %, colour drift, change per 20 s) and `plots.png`. `plot_brightness.py` writes `brightness_vs_time.png`.

A banding score above ~5 % means flicker: the phone's rolling shutter records the light switching on and off as dark stripes.

## Data

Keep the photos (about 24 MB per DNG) out of Git. Put the run folder in the cloud drive under `LeafStudio data/` and link it from the Notion results page (see `docs/PROJECT_RECORDS.md`).

## Files

| File | What it does |
| --- | --- |
| `auto_capture.py` | adb capture loop (tap, export, pull, analyse) |
| `battery_dimming.py` | Per-shot metrics and summary; reads DNG directly (no rawpy) |
| `plot_brightness.py` | Brightness vs time plot |
| `adb_ui.py` | Small helper: `dump` the app's UI, `tap` a label, take a `shot` of the screen |

- `timeline_strip.py`: one thumbnail per N minutes of the lit window, all rendered with the first frame's exposure and white balance, so brightness is comparable (`python tools/lightbox_tests/timeline_strip.py "<run folder>" --every 1`, or `--until-flicker --count 16` to end on the first flickering frame).
