"""LeafStudio light-stability analysis: per-shot light metrics from empty-box photos.

Usage:
    python battery_dimming.py PHOTO_DIR [--kind dng|jpg] [--log LOG.csv] [-o OUT_DIR]

LOG.csv (optional) columns: time (HH:MM or HH:MM:SS, phone clock), voltage, note
  Rows are matched to the photo taken nearest in time (within 120 s).

The lit window is detected once (first lit frame) and reused, so dim or flickering
frames are measured in the same place. Results are cached, so re-running is cheap.

Outputs in OUT_DIR (default PHOTO_DIR/analysis_<kind>): metrics.csv, plots.png, summary.txt
"""
from __future__ import annotations

import argparse
import csv
import re
import sys
from datetime import datetime
from pathlib import Path

import cv2
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "leafcal"))
from leafcal import find_window, load_image, luminance  # noqa: E402

ANALYSIS_LONG = 800
FIXED_WIN = None
NAME_TIME = re.compile(r"(\d{8})[-_](\d{6})")


EPOCH_MS = re.compile(r"_(1\d{12})(?:_|\.)")


def shot_time(p: Path) -> datetime:
    m = EPOCH_MS.search(p.name)
    if m:
        return datetime.fromtimestamp(int(m.group(1)) / 1000)
    m = NAME_TIME.search(p.name)
    if m:
        return datetime.strptime(m.group(1) + m.group(2), "%Y%m%d%H%M%S")
    return datetime.fromtimestamp(p.stat().st_mtime)


def load_dng(p: Path):
    """Minimal reader for Android DngCreator files (uncompressed 16-bit CFA in IFD0).
    Returns half-resolution linear camera-native RGB (0..1) and a clipped mask."""
    import struct
    d = p.read_bytes()
    e = "<" if d[:2] == b"II" else ">"
    off = struct.unpack(e + "I", d[4:8])[0]
    n = struct.unpack(e + "H", d[off:off + 2])[0]
    size = {1: 1, 2: 1, 3: 2, 4: 4, 5: 8, 7: 1, 9: 4, 10: 8, 11: 4, 12: 8}
    fmt = {1: "B", 3: "H", 4: "I", 5: "II", 9: "i", 10: "ii", 11: "f", 12: "d", 7: "B"}
    tags = {}
    for i in range(n):
        ent = d[off + 2 + 12 * i: off + 14 + 12 * i]
        tag, typ, cnt = struct.unpack(e + "HHI", ent[:8])
        nb = size.get(typ, 1) * cnt
        raw = ent[8:12] if nb <= 4 else d[struct.unpack(e + "I", ent[8:12])[0]:][:nb]
        if typ in (5, 10):
            v = struct.unpack(e + fmt[typ][0] * (2 * cnt), raw[:nb])
            vals = [v[k] / v[k + 1] if v[k + 1] else 0 for k in range(0, len(v), 2)]
        elif typ in fmt:
            vals = list(struct.unpack(e + fmt[typ] * cnt, raw[:nb]))
        else:
            vals = list(raw[:nb])
        tags[tag] = vals
    W, H = tags[256][0], tags[257][0]
    if tags.get(259, [1])[0] != 1 or tags[258][0] != 16:
        raise ValueError("DNG is compressed or not 16-bit")
    buf = b"".join(d[o:o + c] for o, c in zip(tags[273], tags[279]))
    cfa = np.frombuffer(buf, dtype=e + "u2")[: W * H].reshape(H, W).astype(np.float32)
    black = float(np.mean(tags.get(50714, [0])))
    white = float(tags.get(50717, [65535])[0])
    pat = tags.get(33422, [0, 1, 1, 2])  # 0=R 1=G 2=B
    planes = {0: [], 1: [], 2: []}
    for k, (dy, dx) in enumerate([(0, 0), (0, 1), (1, 0), (1, 1)]):
        planes[pat[k]].append(cfa[dy::2, dx::2])
    clipped = np.max(np.stack([pl for v in planes.values() for pl in v]), axis=0) >= 0.98 * white
    rgb = np.stack([np.mean(planes[c], axis=0) for c in (0, 1, 2)], axis=-1)
    rgb = np.clip((rgb - black) / (white - black), 0, None)
    return rgb, clipped


def banding(lum: np.ndarray) -> float:
    """Rolling-shutter flicker indicator: residual spread of row/column means (% of mean)
    after removing the smooth lighting falloff. Takes the worse of rows and columns,
    since the sensor readout direction depends on phone orientation."""
    out = []
    for axis in (0, 1):
        prof = lum.mean(axis=axis).astype(np.float64)
        x = np.linspace(-1, 1, prof.size)
        fit = np.polyval(np.polyfit(x, prof, 4), x)
        out.append(100.0 * np.std(prof - fit) / max(prof.mean(), 1e-6))
    return float(max(out))


def analyse(p: Path) -> dict:
    if p.suffix.lower() == ".dng":
        full, clipped = load_dng(p)
    else:
        img = load_image(p)
        full, clipped = img.rgb, img.clipped
    h, w = full.shape[:2]
    s = ANALYSIS_LONG / max(h, w)
    rgb = cv2.resize(full, (round(w * s), round(h * s)), interpolation=cv2.INTER_AREA)
    clip = cv2.resize(clipped.astype(np.uint8), (rgb.shape[1], rgb.shape[0]),
                      interpolation=cv2.INTER_NEAREST).astype(bool)
    lum = luminance(rgb)
    global FIXED_WIN
    if FIXED_WIN is None and float(np.percentile(lum, 99.5)) < 0.01:
        raise ValueError("dark frame before the light came on")
    if FIXED_WIN is None:
        # Detect once on the first (brightest) shot; the phone is clamped so the window doesn't move.
        # Re-detecting per shot fails on dim frames (leafcal's absolute darkness cutoff).
        FIXED_WIN = find_window(lum / max(float(np.percentile(lum, 99.5)), 1e-9))
    win = FIXED_WIN
    x, y, bw, bh = win.bbox
    centre = np.zeros_like(win.mask)
    centre[y + bh // 4: y + 3 * bh // 4, x + bw // 4: x + 3 * bw // 4] = True
    centre &= win.inner
    c = rgb[centre]
    wl = lum[win.inner]
    p5, p95 = np.percentile(wl, [5, 95])
    cy0, cy1, cx0, cx1 = y + bh // 4, y + 3 * bh // 4, x + bw // 4, x + 3 * bw // 4
    return dict(
        R=float(c[:, 0].mean()), G=float(c[:, 1].mean()), B=float(c[:, 2].mean()),
        lum=float(luminance(c[None])[0].mean()),
        p5_p95=float(p5 / p95), clipped_pct=float(100 * clip[win.inner].mean()),
        banding_pct=banding(lum[cy0:cy1, cx0:cx1]),
    )


def read_log(path: Path, day: datetime) -> list[tuple[datetime, float | None, str]]:
    rows = []
    with open(path, newline="", encoding="utf-8-sig") as f:
        for r in csv.DictReader(f):
            t = r.get("time", "").strip()
            if not t:
                continue
            fmt = "%H:%M:%S" if t.count(":") == 2 else "%H:%M"
            tt = datetime.strptime(t, fmt).replace(year=day.year, month=day.month, day=day.day)
            v = r.get("voltage", "").strip()
            rows.append((tt, float(v) if v else None, r.get("note", "").strip()))
    return rows


def cross_time(t: np.ndarray, y: np.ndarray, level: float) -> float | None:
    for i in range(1, len(y)):
        if y[i - 1] >= level > y[i]:
            return float(t[i - 1] + (level - y[i - 1]) * (t[i] - t[i - 1]) / (y[i] - y[i - 1]))
    return None


# ------------------------------------------------------------------ plotting (OpenCV only)

COLS = [(40, 40, 200), (60, 160, 60), (200, 90, 30), (0, 0, 0), (150, 0, 150)]  # BGR


def panel(title, xs, series, xlabel, size=(900, 340)):
    W, H = size
    L, R, T, B = 70, 20, 30, 45
    img = np.full((H, W, 3), 255, np.uint8)
    allx = np.concatenate([np.asarray(x, float) for x in xs])
    ally = np.concatenate([np.asarray(s[1], float) for s in series])
    ok = np.isfinite(ally)
    if not ok.any():
        return img
    x0, x1 = float(np.nanmin(allx)), float(np.nanmax(allx)) or 1.0
    if x1 == x0:
        x1 = x0 + 1
    y0, y1 = float(np.nanmin(ally[ok])), float(np.nanmax(ally[ok]))
    pad = 0.08 * (y1 - y0 or abs(y1) or 1)
    y0, y1 = y0 - pad, y1 + pad
    fx = lambda v: int(L + (v - x0) / (x1 - x0) * (W - L - R))
    fy = lambda v: int(T + (y1 - v) / (y1 - y0) * (H - T - B))
    cv2.rectangle(img, (L, T), (W - R, H - B), (180, 180, 180), 1)
    for k in range(5):
        yv = y0 + k * (y1 - y0) / 4
        cv2.line(img, (L, fy(yv)), (W - R, fy(yv)), (235, 235, 235), 1)
        cv2.putText(img, f"{yv:.3g}", (4, fy(yv) + 4), cv2.FONT_HERSHEY_SIMPLEX, 0.4, (80, 80, 80), 1)
        xv = x0 + k * (x1 - x0) / 4
        cv2.putText(img, f"{xv:.3g}", (fx(xv) - 12, H - B + 16), cv2.FONT_HERSHEY_SIMPLEX, 0.4, (80, 80, 80), 1)
    cv2.putText(img, title, (L, 20), cv2.FONT_HERSHEY_SIMPLEX, 0.55, (0, 0, 0), 1)
    cv2.putText(img, xlabel, (W // 2 - 40, H - 8), cv2.FONT_HERSHEY_SIMPLEX, 0.45, (0, 0, 0), 1)
    lx = W - R - 150
    for i, ((name, ys), x) in enumerate(zip(series, xs)):
        col = COLS[i % len(COLS)]
        pts = [(fx(a), fy(b)) for a, b in zip(x, ys) if np.isfinite(b)]
        for a, b in zip(pts, pts[1:]):
            cv2.line(img, a, b, col, 2, cv2.LINE_AA)
        for p in pts:
            cv2.circle(img, p, 3, col, -1, cv2.LINE_AA)
        cv2.putText(img, name, (lx, T + 18 + 16 * i), cv2.FONT_HERSHEY_SIMPLEX, 0.45, col, 1)
    return img


def main(argv=None) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("photos", type=Path)
    ap.add_argument("--log", type=Path)
    ap.add_argument("-o", "--out", type=Path)
    ap.add_argument("--kind", choices=["jpg", "dng"], default="jpg")
    ap.add_argument("-q", "--quiet", action="store_true")
    a = ap.parse_args(argv)
    out = a.out or a.photos / ("analysis_" + a.kind)
    out.mkdir(parents=True, exist_ok=True)

    exts = {".dng"} if a.kind == "dng" else {".jpg", ".jpeg", ".png", ".tif", ".tiff"}
    files = sorted((p for p in a.photos.iterdir() if p.suffix.lower() in exts and "_calibrated" not in p.name),
                   key=shot_time)
    if not files:
        print("no photos found"); return 1
    import json
    cache_path = out / "cache.json"
    cache = json.loads(cache_path.read_text()) if cache_path.exists() else {}
    global FIXED_WIN
    win_path = out / "window.npz"
    if win_path.exists():
        from leafcal import Window
        z = np.load(win_path)
        FIXED_WIN = Window(z["mask"], z["inner"], tuple(int(v) for v in z["bbox"]), True, 0.0, 0.0)
    rows = []
    for p in files:
        if p.name in cache:
            m = dict(cache[p.name])
        else:
            try:
                m = analyse(p)
            except Exception as e:  # noqa: BLE001
                m = {"error": str(e)}
            cache[p.name] = dict(m)
        if "error" in m:
            if not a.quiet:
                print(f"SKIP {p.name}: {m['error']}")
            continue
        m.update(file=p.name, time=shot_time(p))
        rows.append(m)
        if not a.quiet:
            print(f"{m['time']:%H:%M:%S}  lum={m['lum']:.4f}  clip={m['clipped_pct']:.2f}%  band={m['banding_pct']:.2f}%  {p.name}")
    cache_path.write_text(json.dumps(cache))
    if FIXED_WIN is not None and not win_path.exists():
        np.savez(win_path, mask=FIXED_WIN.mask, inner=FIXED_WIN.inner, bbox=np.array(FIXED_WIN.bbox))
    if not rows:
        print("no analysable photos"); return 1

    t0 = rows[0]["time"]
    base = rows[0]
    log = read_log(a.log, t0) if a.log else []
    for r in rows:
        r["min"] = (r["time"] - t0).total_seconds() / 60
        r["lum_rel"] = r["lum"] / base["lum"]
        for ch in "RGB":
            r[ch + "_rel"] = r[ch] / base[ch]
        r["B/G"] = r["B"] / r["G"]
        r["R/G"] = r["R"] / r["G"]
        r["voltage"], r["note"] = None, ""
        if log:
            best = min(log, key=lambda e: abs((e[0] - r["time"]).total_seconds()))
            if abs((best[0] - r["time"]).total_seconds()) <= 120:
                r["voltage"], r["note"] = best[1], best[2]

    keys = ["file", "time", "min", "voltage", "lum_rel", "R_rel", "G_rel", "B_rel", "R", "G", "B", "lum",
            "B/G", "R/G", "p5_p95", "clipped_pct", "banding_pct", "note"]
    with open(out / "metrics.csv", "w", newline="") as f:
        wr = csv.DictWriter(f, fieldnames=keys, extrasaction="ignore")
        wr.writeheader()
        for r in rows:
            wr.writerow({k: (f"{r[k]:.5g}" if isinstance(r[k], float) else r[k]) for k in keys})

    t = np.array([r["min"] for r in rows])
    lum = np.array([r["lum_rel"] for r in rows])
    lines = [f"shots: {len(rows)} over {t[-1]:.1f} min (first {t0:%H:%M:%S})",
             f"final brightness: {100 * lum[-1]:.1f} % of first shot"]
    for lvl in (0.9, 0.8, 0.5):
        ct = cross_time(t, lum, lvl)
        lines.append(f"time to {int(lvl * 100)} %: " + (f"{ct:.1f} min" if ct is not None else "not reached"))
    bg, rg = np.array([r["B/G"] for r in rows]), np.array([r["R/G"] for r in rows])
    lines.append(f"B/G drift: {100 * (bg[-1] / bg[0] - 1):+.2f} %   R/G drift: {100 * (rg[-1] / rg[0] - 1):+.2f} %")
    # brightness change per 20 s: from shot pairs < 90 s apart (direct), else local slope
    dt_s = np.diff(t) * 60
    dl = np.diff(lum)
    close = dt_s < 90
    if close.any():
        per20 = 100 * np.abs(dl[close]) / dt_s[close] * 20
        lines.append(f"change in 20 s (from {close.sum()} close shot pairs): median {np.median(per20):.2f} %, max {per20.max():.2f} %")
    far = ~close
    if far.any():
        per20 = 100 * np.abs(dl[far]) / dt_s[far] * 20
        lines.append(f"change in 20 s (from the slow trend): median {np.median(per20):.3f} %, max {per20.max():.3f} %")
    band = np.array([r["banding_pct"] for r in rows])
    thr = max(3 * np.median(band[: max(3, len(band) // 4)]), 0.5)
    flick = [r for r in rows if r["banding_pct"] > thr]
    lines.append(f"banding threshold {thr:.2f} %: " + (
        f"first exceeded at {flick[0]['min']:.1f} min ({flick[0]['file']})" if flick else "never exceeded"))
    dips = [rows[i + 1] for i in range(len(rows) - 1) if lum[i + 1] < lum[i] - 0.05 and i + 2 < len(rows) and lum[i + 2] > lum[i + 1] + 0.03]
    if dips:
        lines.append("isolated dark shots (dropouts?): " + ", ".join(f"{d['min']:.1f} min" for d in dips))
    lines.append(f"clipped in window, max: {max(r['clipped_pct'] for r in rows):.2f} %   P5/P95 range: "
                 f"{min(r['p5_p95'] for r in rows):.3f}-{max(r['p5_p95'] for r in rows):.3f}")
    (out / "summary.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("\n".join(lines))

    P = [panel("Brightness (luminance, 1 = first shot)", [t], [("lum", lum)], "minutes"),
         panel("Channels (1 = first shot)", [t] * 3, [(c, [r[c + "_rel"] for r in rows]) for c in "RGB"], "minutes"),
         panel("Color ratios", [t] * 2, [("B/G", bg), ("R/G", rg)], "minutes"),
         panel("Uniformity P5/P95 and banding %", [t] * 2,
               [("P5/P95", [r["p5_p95"] for r in rows]), ("band %/10", band / 10)], "minutes")]
    volts = [(r["voltage"], r["lum_rel"]) for r in rows if r["voltage"] is not None]
    if len(volts) >= 2:
        P.append(panel("Battery voltage (V)", [t], [("V", [r["voltage"] if r["voltage"] is not None else np.nan for r in rows])], "minutes"))
        v = np.array(volts)
        o = np.argsort(v[:, 0])
        P.append(panel("Brightness vs voltage", [v[o, 0]], [("lum", v[o, 1])], "volts"))
    cv2.imwrite(str(out / "plots.png"), np.vstack(P))
    print(f"\nwrote {out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
