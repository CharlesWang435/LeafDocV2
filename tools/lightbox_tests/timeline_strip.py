"""Timeline strip of a light-stability run: small thumbnails of the lit window, all rendered
with ONE fixed exposure and white balance, so thumbnail brightness is directly comparable.

    python timeline_strip.py RUN_DIR [--every 1.0] [--title "..."] [--rows 2]

RUN_DIR must hold the DNGs and analysis_dng/ (metrics.csv, window.npz) from battery_dimming.py.
Writes RUN_DIR/timeline_strip.png.

Rendering: linear camera RGB from the DNG -> white-balanced and scaled with gains taken from
the FIRST lit frame (its window centre maps to 85 % linear) -> sRGB. Every frame uses the same
gains, so a frame at 50 % light really is half as bright, and colour drift stays visible.
"""
from __future__ import annotations

import argparse
import csv
import sys
from pathlib import Path

import cv2
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from battery_dimming import load_dng  # noqa: E402

TILE_W = 220


def to_srgb(x: np.ndarray) -> np.ndarray:
    x = np.clip(x, 0, 1)
    return np.where(x <= 0.0031308, 12.92 * x, 1.055 * np.power(x, 1 / 2.4) - 0.055)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("run", type=Path)
    ap.add_argument("--every", type=float, default=1.0, help="minutes between thumbnails")
    ap.add_argument("--title", default="LeafStudio light over time")
    ap.add_argument("--rows", type=int, default=2)
    ap.add_argument("--until-flicker", action="store_true",
                    help="end on the first flickering frame; spread --count frames evenly up to it")
    ap.add_argument("--count", type=int, default=16, help="thumbnails with --until-flicker")
    ap.add_argument("--offset", type=float, default=0.0,
                    help="minutes to add to the labels, e.g. time from switch-on to the first photo")
    a = ap.parse_args()

    rows = list(csv.DictReader(open(a.run / "analysis_dng" / "metrics.csv")))
    t = np.array([float(r["min"]) for r in rows])
    band = np.array([float(r["banding_pct"]) for r in rows])
    if a.until_flicker and (band > 5).any():
        last = int(np.argmax(band > 5))
        picks = sorted({int(round(v)) for v in np.linspace(0, last, a.count)})
    else:
        picks = sorted({int(np.argmin(abs(t - m))) for m in np.arange(0, t[-1] + 1e-6, a.every)})

    z = np.load(a.run / "analysis_dng" / "window.npz")
    mask_small = z["mask"]
    x, y, bw, bh = (int(v) for v in z["bbox"])
    sh, sw = mask_small.shape

    gains = None
    tiles = []
    for k in picks:
        rgb, _ = load_dng(a.run / rows[k]["file"])
        H, W = rgb.shape[:2]
        sx, sy = W / sw, H / sh
        crop = rgb[int(y * sy):int((y + bh) * sy), int(x * sx):int((x + bw) * sx)]
        if gains is None:
            ch, cw = crop.shape[:2]
            centre = crop[ch // 4: 3 * ch // 4, cw // 4: 3 * cw // 4].reshape(-1, 3).mean(0)
            gains = 0.85 / centre  # neutral white at 85 % for the first lit frame
        th = int(round(TILE_W * crop.shape[0] / crop.shape[1]))
        small = cv2.resize(crop, (TILE_W, th), interpolation=cv2.INTER_AREA)
        tiles.append((k, (to_srgb(small * gains) * 255 + 0.5).astype(np.uint8)))

    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    n = len(tiles)
    cols = int(np.ceil(n / a.rows))
    th = tiles[0][1].shape[0]
    fig_w = cols * 1.55
    fig_h = a.rows * (1.55 * th / TILE_W + 0.62) + 0.75
    fig, axes = plt.subplots(a.rows, cols, figsize=(fig_w, fig_h), dpi=160, squeeze=False)
    fig.patch.set_facecolor("white")
    INK, INK2, WARN = "#191919", "#666666", "#c2410c"
    for ax in axes.flat:
        ax.axis("off")
    for i, (k, img) in enumerate(tiles):
        ax = axes.flat[i]
        ax.imshow(img)
        lum = 100 * float(rows[k]["lum_rel"])
        flick = band[k] > 5
        tl = t[k] + a.offset
        ax.set_title(f"{tl:.1f} min" if (a.until_flicker or a.every < 1) else f"{tl:.0f} min", fontsize=9, color=INK2, pad=3)
        ax.text(0.5, -0.06, f"{lum:.0f} %" + ("  flicker" if flick else ""), transform=ax.transAxes,
                ha="center", va="top", fontsize=9.5, color=WARN if flick else INK,
                fontweight="bold" if i == 0 or flick else "normal")
    fig.suptitle(a.title, x=0.01, ha="left", fontsize=12, color=INK, fontweight="bold")
    import textwrap
    note = ("Lit window only. Every thumbnail uses the same exposure and white balance "
            "(taken from the first frame), so brightness and colour are directly comparable. "
            "% = window-centre brightness vs the first frame.")
    fig.text(0.01, 0.005, "\n".join(textwrap.wrap(note, int(fig_w * 15))), fontsize=7.5, color=INK2,
             ha="left", va="bottom")
    fig.tight_layout(rect=(0, 0.03, 1, 0.97), w_pad=0.4, h_pad=1.2)
    out = a.run / "timeline_strip.png"
    fig.savefig(out, facecolor="white")
    print(out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
