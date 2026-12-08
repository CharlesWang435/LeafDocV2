"""LeafStudio calibration: turn photos from the backlit LeafStudio box into calibrated
leaf transmittance images, from any phone and any camera app.

The box lights the leaf from below through an opal diffuser. The bare diffuser around
the leaf is therefore a built-in white reference in every photo: dividing the image by
the diffuser brightness (fitted as a smooth surface under the leaf) gives the leaf's
transmittance per color channel. That one division removes the phone's white balance,
the LEDs' color, uneven lighting, vignetting and exposure, so different phones agree.

Usage:
    python leafcal.py INPUT_DIR [-o OUTPUT_DIR] [--blank BLANK_IMAGE]

Outputs per image (in OUTPUT_DIR, default INPUT_DIR/calibrated):
    <name>_transmittance.tif   16-bit linear RGB transmittance (diffuser = 1.0)
    <name>_display.jpg         sRGB image for viewing and sharing (white background)
    <name>_mask.png            leaf mask (white = leaf)
    qc_report.csv              one row per image: status, exposure, fit quality, scale, leaf stats
"""

from __future__ import annotations

import argparse
import csv
import sys
from dataclasses import dataclass, field, asdict
from pathlib import Path

import numpy as np
import cv2

__version__ = "0.1.0"

# Lit diffuser window of the LeafStudio Proto 1 box, in mm (long side, short side).
WINDOW_MM = (145.0, 135.0)

RASTER_EXT = {".jpg", ".jpeg", ".png", ".tif", ".tiff"}
RAW_EXT = {".dng"}

ANALYSIS_LONG_SIDE = 800      # px, working resolution for detection and fitting
LEAF_T_THRESHOLD = 0.85       # luminance transmittance below this = leaf
CLIP_FAIL_FRACTION = 0.02     # >2 % of diffuser clipped -> FAIL
FIT_RMS_WARN = 0.03           # background residual after correction
FIT_RMS_FAIL = 0.08
UNDEREXPOSED_LEVEL = 0.12     # median linear diffuser level


# ---------------------------------------------------------------- color helpers

def srgb_to_linear(x: np.ndarray) -> np.ndarray:
    x = x.astype(np.float32)
    return np.where(x <= 0.04045, x / 12.92, ((x + 0.055) / 1.055) ** 2.4).astype(np.float32)


def linear_to_srgb(x: np.ndarray) -> np.ndarray:
    x = np.clip(x, 0.0, 1.0).astype(np.float32)
    return np.where(x <= 0.0031308, 12.92 * x, 1.055 * np.power(x, 1 / 2.4) - 0.055).astype(np.float32)


def luminance(rgb: np.ndarray) -> np.ndarray:
    return (0.2126 * rgb[..., 0] + 0.7152 * rgb[..., 1] + 0.0722 * rgb[..., 2]).astype(np.float32)


# ---------------------------------------------------------------- loading / saving

@dataclass
class Loaded:
    rgb: np.ndarray        # HxWx3 float32, linear
    clipped: np.ndarray    # HxW bool, any channel at sensor/encoding maximum
    kind: str              # "DNG (linear)" or "JPEG/PNG/TIFF (approx. linear)"


def _read_bytes_image(path: Path) -> np.ndarray:
    # imdecode instead of imread so non-ASCII Windows paths work.
    data = np.fromfile(str(path), dtype=np.uint8)
    img = cv2.imdecode(data, cv2.IMREAD_COLOR | cv2.IMREAD_ANYDEPTH)
    if img is None:
        raise ValueError("could not decode image")
    return img


def load_image(path: Path) -> Loaded:
    ext = path.suffix.lower()
    if ext in RAW_EXT:
        try:
            import rawpy
        except ImportError as e:
            raise RuntimeError("DNG input needs rawpy: pip install rawpy") from e
        with rawpy.imread(str(path)) as raw:
            rgb16 = raw.postprocess(
                gamma=(1, 1), no_auto_bright=True, output_bps=16,
                use_camera_wb=True, output_color=rawpy.ColorSpace.sRGB,
            )
        rgb = rgb16.astype(np.float32) / 65535.0
        clipped = rgb16.max(axis=2) >= 65000
        return Loaded(rgb, clipped, "DNG (linear)")

    if ext in RASTER_EXT:
        bgr = _read_bytes_image(path)
        maxval = 65535.0 if bgr.dtype == np.uint16 else 255.0
        clipped = bgr.max(axis=2) >= (maxval - (2 if maxval == 255.0 else 300))
        rgb = cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB).astype(np.float32) / maxval
        return Loaded(srgb_to_linear(rgb), clipped, "JPEG/PNG/TIFF (approx. linear)")

    raise ValueError(f"unsupported file type {ext}")


def _write(path: Path, ext: str, img: np.ndarray, params: list[int] | None = None) -> None:
    ok, buf = cv2.imencode(ext, img, params or [])
    if not ok:
        raise IOError(f"could not encode {path.name}")
    buf.tofile(str(path))


# ---------------------------------------------------------------- geometry

@dataclass
class Window:
    mask: np.ndarray            # analysis-res bool, lit window (leaf included)
    inner: np.ndarray           # eroded mask used for background fitting
    bbox: tuple[int, int, int, int]  # x, y, w, h at analysis res
    in_frame: bool              # window edges all visible (scale is measurable)
    long_px: float
    short_px: float


def find_window(lum: np.ndarray) -> Window:
    h, w = lum.shape
    ref = float(np.percentile(lum, 99.5))
    if ref <= 0.02:
        raise ValueError("image is dark: no lit diffuser found (box closed? LEDs on?)")
    bright = (lum > 0.3 * ref).astype(np.uint8)
    bright = cv2.morphologyEx(bright, cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
    n, labels, stats, _ = cv2.connectedComponentsWithStats(bright, connectivity=8)
    if n < 2:
        raise ValueError("no lit diffuser region found")
    biggest = 1 + int(np.argmax(stats[1:, cv2.CC_STAT_AREA]))
    pts = cv2.findNonZero((labels == biggest).astype(np.uint8))
    hull = cv2.convexHull(pts)

    mask = np.zeros((h, w), np.uint8)
    cv2.fillConvexPoly(mask, hull, 1)
    margin = max(3, int(0.015 * max(h, w)))
    inner = cv2.erode(mask, np.ones((2 * margin + 1, 2 * margin + 1), np.uint8))

    hp = hull.reshape(-1, 2)
    in_frame = bool(hp[:, 0].min() > 2 and hp[:, 1].min() > 2
                    and hp[:, 0].max() < w - 3 and hp[:, 1].max() < h - 3)
    (_, _), (rw, rh), _ = cv2.minAreaRect(hull)
    x, y, bw, bh = cv2.boundingRect(hull)
    return Window(mask.astype(bool), inner.astype(bool), (x, y, bw, bh), in_frame,
                  float(max(rw, rh)), float(min(rw, rh)))


# ---------------------------------------------------------------- background fitting

def _design(u: np.ndarray, v: np.ndarray, degree: int) -> np.ndarray:
    cols = [u ** i * v ** j for i in range(degree + 1) for j in range(degree + 1 - i)]
    return np.stack(cols, axis=-1)


def fit_surface(img: np.ndarray, sample: np.ndarray, degree: int, max_pts: int = 30000) -> np.ndarray:
    """Robust per-channel 2D polynomial fit of img over the pixels in `sample`;
    returns the surface evaluated over the whole image."""
    h, w = sample.shape
    ys, xs = np.nonzero(sample)
    if len(xs) < 50:
        raise ValueError("too little bare diffuser to fit the background")
    if len(xs) > max_pts:
        idx = np.random.default_rng(0).choice(len(xs), max_pts, replace=False)
        ys, xs = ys[idx], xs[idx]
    u, v = xs / w * 2 - 1, ys / h * 2 - 1
    a = _design(u, v, degree)
    gu, gv = np.meshgrid(np.arange(w) / w * 2 - 1, np.arange(h) / h * 2 - 1)
    ag = _design(gu.ravel(), gv.ravel(), degree)

    out = np.empty((h, w, img.shape[2]), np.float32)
    for c in range(img.shape[2]):
        z = img[ys, xs, c].astype(np.float64)
        keep = np.ones(len(z), bool)
        for _ in range(4):  # sigma-clipping rejects dust, specks, missed leaf edges
            coef, *_ = np.linalg.lstsq(a[keep], z[keep], rcond=None)
            r = z - a @ coef
            mad = np.median(np.abs(r[keep])) * 1.4826 + 1e-9
            keep = np.abs(r) < 3 * mad
        out[..., c] = (ag @ coef).reshape(h, w)
    return out


def _clean_mask(mask: np.ndarray, k: int) -> np.ndarray:
    m = mask.astype(np.uint8)
    kernel = np.ones((k, k), np.uint8)
    m = cv2.morphologyEx(m, cv2.MORPH_OPEN, kernel)
    m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, kernel)
    return m.astype(bool)


# ---------------------------------------------------------------- calibration

@dataclass
class QC:
    file: str
    status: str = "PASS"
    notes: list[str] = field(default_factory=list)
    input_kind: str = ""
    width: int = 0
    height: int = 0
    window_in_frame: bool = False
    mm_per_px: float | None = None
    diffuser_level: float = 0.0
    diffuser_clipped_pct: float = 0.0
    background_fit_rms_pct: float = 0.0
    fit_degree: int = 0
    used_blank: bool = False
    leaf_coverage_pct: float = 0.0
    leaf_area_mm2: float | None = None
    leaf_length_mm: float | None = None
    leaf_width_mm: float | None = None
    leaf_T_R: float | None = None
    leaf_T_G: float | None = None
    leaf_T_B: float | None = None

    def flag(self, level: str, note: str) -> None:
        self.notes.append(note)
        if level == "FAIL" or (level == "WARN" and self.status == "PASS"):
            self.status = level


@dataclass
class Result:
    transmittance: np.ndarray   # HxWx3 float32, cropped to the window
    leaf_mask: np.ndarray       # HxW bool, cropped
    window_mask: np.ndarray     # HxW bool, cropped
    qc: QC


def calibrate(img: Loaded, name: str, blank: Loaded | None = None) -> Result:
    qc = QC(file=name, input_kind=img.kind)
    H, W = img.rgb.shape[:2]
    qc.width, qc.height = W, H
    s = ANALYSIS_LONG_SIDE / max(H, W)
    sw, sh = max(1, round(W * s)), max(1, round(H * s))
    small = cv2.resize(img.rgb, (sw, sh), interpolation=cv2.INTER_AREA)
    clip_small = cv2.resize(img.clipped.astype(np.uint8), (sw, sh), interpolation=cv2.INTER_NEAREST).astype(bool)

    win = find_window(luminance(small))
    qc.window_in_frame = win.in_frame
    if win.in_frame:
        qc.mm_per_px = round(((WINDOW_MM[0] / win.long_px) + (WINDOW_MM[1] / win.short_px)) / 2 * s, 5)
    else:
        qc.flag("WARN", "lit window not fully in frame: no scale (mm/px) or leaf area")

    blank_small = None
    if blank is not None:
        if blank.rgb.shape[:2] != (H, W):
            if abs(blank.rgb.shape[1] / blank.rgb.shape[0] - W / H) > 0.01:
                raise ValueError("blank frame has a different aspect ratio (different camera or orientation)")
        blank_small = cv2.resize(cv2.GaussianBlur(blank.rgb, (0, 0), 2), (sw, sh), interpolation=cv2.INTER_AREA)
        qc.used_blank = True

    # Iterate: fit the diffuser surface on background pixels, re-segment the leaf.
    lum_s = luminance(small)
    bg = win.inner & ~clip_small & (lum_s > 0.75 * np.percentile(lum_s[win.inner], 95))
    for _ in range(3):
        frac = bg.sum() / max(1, win.inner.sum())
        degree = 4 if frac > 0.25 else 2 if frac > 0.08 else 1
        if blank_small is not None:
            ratio = small / np.maximum(blank_small, 1e-4)
            surf = blank_small * fit_surface(ratio, bg, 1)
        else:
            surf = fit_surface(small, bg, degree)
        t_lum = luminance(small / np.maximum(surf, 1e-4))
        leaf = _clean_mask(win.mask & (t_lum < LEAF_T_THRESHOLD), 3)
        grow = cv2.dilate(leaf.astype(np.uint8), np.ones((7, 7), np.uint8)).astype(bool)
        bg = win.inner & ~grow & ~clip_small
    qc.fit_degree = 1 if blank_small is not None else degree

    # Quality checks on the bare diffuser.
    bg_all = win.inner & ~grow
    qc.diffuser_clipped_pct = round(100 * float((clip_small & bg_all).sum()) / max(1, bg_all.sum()), 2)
    if qc.diffuser_clipped_pct > 100 * CLIP_FAIL_FRACTION:
        qc.flag("FAIL", "diffuser overexposed: lower exposure (about -1 EV) and retake")
    level = float(np.median(luminance(small)[bg])) if bg.any() else 0.0
    qc.diffuser_level = round(level, 4)
    if level < UNDEREXPOSED_LEVEL:
        qc.flag("WARN", "diffuser underexposed: image will be noisy, raise exposure")
    if bg.any():
        resid = luminance(small)[bg] / np.maximum(luminance(surf)[bg], 1e-4) - 1
        qc.background_fit_rms_pct = round(100 * float(np.sqrt(np.mean(resid ** 2))), 2)
        if qc.background_fit_rms_pct > 100 * FIT_RMS_FAIL:
            qc.flag("FAIL", "background is not smooth (shadow, dirt, or phone HDR/tone mapping)")
        elif qc.background_fit_rms_pct > 100 * FIT_RMS_WARN:
            qc.flag("WARN", "background fit is rough; a blank frame (--blank) may help")
    if bg.sum() / max(1, win.inner.sum()) < 0.08:
        qc.flag("WARN", "leaf covers almost the whole window: little diffuser left to calibrate from")
    if img.kind.startswith("JPEG"):
        qc.notes.append("JPEG input: values are approximate (phone tone curve); DNG is exact")

    # Full resolution: divide by the upscaled surface, crop to the window.
    x, y, bw, bh = win.bbox
    X0, Y0 = int(x / s), int(y / s)
    X1, Y1 = min(W, int(np.ceil((x + bw) / s))), min(H, int(np.ceil((y + bh) / s)))
    surf_full = cv2.resize(surf, (W, H), interpolation=cv2.INTER_LINEAR)[Y0:Y1, X0:X1]
    if blank is not None:
        # Keep the blank's fine structure (strip pattern) at full resolution.
        bl = cv2.GaussianBlur(blank.rgb, (0, 0), 2)
        if bl.shape[:2] != (H, W):
            bl = cv2.resize(bl, (W, H), interpolation=cv2.INTER_LINEAR)
        bl_small_up = cv2.resize(blank_small, (W, H), interpolation=cv2.INTER_LINEAR)
        surf_full = surf_full * (bl[Y0:Y1, X0:X1] / np.maximum(bl_small_up[Y0:Y1, X0:X1], 1e-4))
    T = img.rgb[Y0:Y1, X0:X1] / np.maximum(surf_full, 1e-4)
    del surf_full

    wmask = cv2.resize(win.mask.astype(np.uint8), (W, H), interpolation=cv2.INTER_NEAREST)[Y0:Y1, X0:X1].astype(bool)
    k = max(3, int(round(1 / s)) | 1)
    leaf_full = _clean_mask(wmask & (luminance(T) < LEAF_T_THRESHOLD), k)
    T[~wmask] = 1.0

    n_leaf = int(leaf_full.sum())
    qc.leaf_coverage_pct = round(100 * n_leaf / max(1, int(wmask.sum())), 2)
    if n_leaf < 0.005 * wmask.sum():
        qc.flag("WARN", "no leaf found")
    else:
        m = T[leaf_full]
        qc.leaf_T_R, qc.leaf_T_G, qc.leaf_T_B = (round(float(v), 4) for v in m.mean(axis=0))
        if qc.mm_per_px:
            qc.leaf_area_mm2 = round(n_leaf * qc.mm_per_px ** 2, 1)
            # Length and width: sides of the smallest rotated rectangle around the leaf.
            hull = cv2.convexHull(cv2.findNonZero(leaf_full.astype(np.uint8)))
            (_, _), (rw, rh), _ = cv2.minAreaRect(hull)
            qc.leaf_length_mm = round(max(rw, rh) * qc.mm_per_px, 1)
            qc.leaf_width_mm = round(min(rw, rh) * qc.mm_per_px, 1)
    return Result(T, leaf_full, wmask, qc)


def save_outputs(res: Result, out_dir: Path, stem: str, white_background: bool = True) -> None:
    T = np.clip(res.transmittance, 0.0, 1.0)
    t16 = (T * 65535 + 0.5).astype(np.uint16)
    _write(out_dir / f"{stem}_transmittance.tif", ".tif", cv2.cvtColor(t16, cv2.COLOR_RGB2BGR))

    disp = T.copy()
    if white_background:
        near_leaf = cv2.dilate(res.leaf_mask.astype(np.uint8), np.ones((9, 9), np.uint8)).astype(bool)
        disp[~near_leaf] = 1.0
    d8 = (linear_to_srgb(disp) * 255 + 0.5).astype(np.uint8)
    _write(out_dir / f"{stem}_display.jpg", ".jpg", cv2.cvtColor(d8, cv2.COLOR_RGB2BGR),
           [cv2.IMWRITE_JPEG_QUALITY, 95])
    _write(out_dir / f"{stem}_mask.png", ".png", res.leaf_mask.astype(np.uint8) * 255)


# ---------------------------------------------------------------- batch CLI

QC_FIELDS = [f for f in QC.__dataclass_fields__ if f != "notes"] + ["notes"]


def find_inputs(in_dir: Path, out_dir: Path) -> list[Path]:
    exts = RASTER_EXT | RAW_EXT
    return sorted(p for p in in_dir.iterdir()
                  if p.is_file() and p.suffix.lower() in exts and out_dir not in p.parents)


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Calibrate LeafStudio lightbox photos (batch).")
    ap.add_argument("input", type=Path, help="folder of photos (JPEG, PNG, TIFF or DNG)")
    ap.add_argument("-o", "--output", type=Path, help="output folder (default: INPUT/calibrated)")
    ap.add_argument("--blank", type=Path,
                    help="photo of the empty closed box, same phone and settings. Files with "
                         "'blank' in the name are used automatically.")
    ap.add_argument("--keep-background", action="store_true",
                    help="don't whiten the background in the display JPEG")
    ap.add_argument("--version", action="version", version=f"leafcal {__version__}")
    args = ap.parse_args(argv)

    in_dir: Path = args.input
    if not in_dir.is_dir():
        print(f"Not a folder: {in_dir}", file=sys.stderr)
        return 2
    out_dir: Path = args.output or in_dir / "calibrated"
    out_dir.mkdir(parents=True, exist_ok=True)

    files = find_inputs(in_dir, out_dir)
    blank_path = args.blank or next((p for p in files if "blank" in p.stem.lower()), None)
    files = [p for p in files if p != blank_path]
    blank = load_image(blank_path) if blank_path else None
    if blank_path:
        print(f"Using blank frame: {blank_path.name}")
    if not files:
        print("No images found.", file=sys.stderr)
        return 1

    rows, counts = [], {"PASS": 0, "WARN": 0, "FAIL": 0, "ERROR": 0}
    for i, p in enumerate(files, 1):
        try:
            res = calibrate(load_image(p), p.name, blank)
            save_outputs(res, out_dir, p.stem, not args.keep_background)
            qc = res.qc
        except Exception as e:  # keep going: one bad photo shouldn't stop the batch
            qc = QC(file=p.name, status="ERROR", notes=[str(e)])
        counts[qc.status] += 1
        row = asdict(qc)
        row["notes"] = "; ".join(qc.notes)
        rows.append(row)
        print(f"[{i}/{len(files)}] {qc.status:5} {p.name}" + (f"  - {row['notes']}" if qc.status != "PASS" else ""))

    with open(out_dir / "qc_report.csv", "w", newline="", encoding="utf-8") as f:
        wr = csv.DictWriter(f, fieldnames=QC_FIELDS)
        wr.writeheader()
        wr.writerows(rows)

    print(f"\nDone: {counts['PASS']} pass, {counts['WARN']} warn, {counts['FAIL']} fail, "
          f"{counts['ERROR']} error. Results in {out_dir}")
    return 0 if counts["FAIL"] == counts["ERROR"] == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
