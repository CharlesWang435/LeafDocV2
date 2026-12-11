# leafcal: batch calibration for LeafStudio photos

`leafcal` turns photos taken in the LeafStudio lightbox into calibrated, comparable leaf images, from **any phone and any camera app**. The LeafStudio app doesn't need to be installed.

## How it works

The box lights the leaf from below through an opal diffuser, so the bare diffuser around the leaf is a white reference in every photo. `leafcal` finds the lit window, fits the diffuser's brightness as a smooth surface (including under the leaf), and divides the photo by it. The result is the leaf's **transmittance** per color channel: 1.0 = bare diffuser, 0 = no light through.

That one division removes the phone's white balance, the LEDs' color, uneven lighting, vignetting and exposure, so two different phones give the same numbers for the same leaf. The known window size (145 × 135 mm) also gives the image scale, so leaf area comes out in mm², and length and width in mm. Length and width are the sides of the smallest rotated rectangle around the leaf, so the leaf can sit at any angle. They measure only what is inside the window: for a leaf longer than the window, length is the length of the visible piece.

## Install

Needs Python 3.10+.

```powershell
pip install -r tools/leafcal/requirements.txt
```

## Use

Put a session's photos in one folder, then run:

```powershell
python tools/leafcal/leafcal.py "D:\photos\2026-12-10 field A"
```

Results go to a `calibrated` subfolder:

| File | What it is |
|---|---|
| `<name>_transmittance.tif` | 16-bit linear RGB transmittance (bare diffuser = 65535). Use this for measurement. |
| `<name>_display.jpg` | sRGB image with a clean white background, for viewing and sharing |
| `<name>_mask.png` | Leaf mask (white = leaf) |
| `qc_report.csv` | One row per photo: status, exposure, fit quality, mm/px, leaf area, leaf length and width, mean leaf transmittance (R, G, B) |

**Optional blank frame:** a photo of the empty closed box, taken with the same phone and settings. It improves accuracy when the leaf covers most of the window. Name it with `blank` in the filename (for example `blank.jpg`) and it's picked up automatically, or pass `--blank path`.

## Taking the photos (any phone)

Best to worst:

1. **RAW (DNG)**: exact. Use the phone's Pro/Manual mode with RAW enabled, or the free Open Camera app (Settings → Photo settings → RAW).
2. **Pro/Manual mode JPEG**: good. Fix ISO, shutter speed and white balance (any preset). Turn HDR and scene optimizer off.
3. **Auto JPEG**: works, but values are approximate because the phone's tone mapping changes from shot to shot.

For all of them:

- **Don't overexpose the diffuser.** If the QC report says "diffuser overexposed", lower exposure (about −1 EV) and retake. A clipped white reference can't be used.
- Keep the whole lit window in the frame. If you can't, there's no scale, area, length or width, and the report warns you.
- Use the main (1×) camera if it can focus at the box's distance.

## QC status

- **PASS**: usable.
- **WARN**: usable with a caveat, given in `notes` (for example JPEG approximation, no scale, leaf covering most of the window).
- **FAIL**: retake (for example overexposed diffuser, or a background that isn't smooth: shadow, dirt, or phone HDR).
- **ERROR**: the file couldn't be processed.

## Tests

```powershell
python -m pytest tools/leafcal
```

The tests build synthetic photos of a known leaf as two different phones would see it (different color casts, exposure and vignetting) and check that the transmittance, scale, leaf area, length and width come back within tolerance, and that the two phones agree.

## Limits (current version)

- Calibration is to the diffuser's white, not to standard color values. Mapping to standard color space needs a transmissive color target (ND and color gel strips), which is planned.
- JPEG input assumes an sRGB tone curve. Phones bend this curve, so JPEG numbers are approximate. DNG is exact.
- Leaves paler than 85 % transmittance aren't separated from the background.
