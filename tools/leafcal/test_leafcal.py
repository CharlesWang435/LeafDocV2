"""Synthetic end-to-end tests for leafcal: build photos of a known leaf on an unevenly lit,
color-cast diffuser (as different phones would see it), run the batch CLI, and check that the
recovered transmittance and scale match the truth.

Run:  python -m pytest tools/leafcal   (or)   python tools/leafcal/test_leafcal.py
"""

import csv
import sys
import tempfile
from pathlib import Path

import numpy as np
import cv2

sys.path.insert(0, str(Path(__file__).parent))
import leafcal  # noqa: E402

W, H = 4000, 3000
MM_PER_PX = 0.05                     # window 145 x 135 mm -> 2900 x 2700 px
LEAF_T = np.array([0.08, 0.35, 0.04])  # true leaf transmittance (R, G, B)
VEIN_T = np.array([0.20, 0.55, 0.10])


def make_scene(gain: float, cast=(1.0, 0.93, 0.78), vignette=0.35, leaf=True, seed=0) -> np.ndarray:
    """Linear RGB photo: dark walls, lit window with vignetting and a color cast, leaf in the middle."""
    rng = np.random.default_rng(seed)
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    wx, wy = int(145 / MM_PER_PX), int(135 / MM_PER_PX)
    x0, y0 = (W - wx) // 2, (H - wy) // 2
    r2 = ((xx - W / 2) / (W / 2)) ** 2 + ((yy - H / 2) / (H / 2)) ** 2
    light = gain * (1 - vignette * r2) * (1 + 0.04 * np.sin(xx / 400))  # strips + falloff
    img = np.full((H, W, 3), 0.008, np.float32)
    inwin = (xx >= x0) & (xx < x0 + wx) & (yy >= y0) & (yy < y0 + wy)
    T = np.ones((H, W, 3), np.float32)
    if leaf:
        ell = ((xx - W / 2) / 1000) ** 2 + ((yy - H / 2) / 650) ** 2 < 1
        vein = ell & (np.abs(yy - H / 2) < 12)
        T[ell] = LEAF_T
        T[vein] = VEIN_T
    for c in range(3):
        img[..., c] = np.where(inwin, light * cast[c] * T[..., c], img[..., c])
    img += rng.normal(0, 0.002, img.shape).astype(np.float32)
    return np.clip(img, 0, 1)


def save_jpeg(path: Path, lin: np.ndarray) -> None:
    srgb = (leafcal.linear_to_srgb(lin) * 255 + 0.5).astype(np.uint8)
    cv2.imencode(".jpg", cv2.cvtColor(srgb, cv2.COLOR_RGB2BGR), [cv2.IMWRITE_JPEG_QUALITY, 95])[1].tofile(str(path))


def run_batch(files: dict[str, np.ndarray], extra_args=()) -> dict[str, dict]:
    tmp = Path(tempfile.mkdtemp(prefix="leafcal_test_"))
    for name, lin in files.items():
        save_jpeg(tmp / name, lin)
    leafcal.main([str(tmp), *extra_args])
    with open(tmp / "calibrated" / "qc_report.csv", encoding="utf-8") as f:
        return {r["file"]: r for r in csv.DictReader(f)}


def leaf_T(row) -> np.ndarray:
    return np.array([float(row["leaf_T_R"]), float(row["leaf_T_G"]), float(row["leaf_T_B"])])


def expected_mean_T() -> np.ndarray:
    ell_area = np.pi * 1000 * 650
    vein_frac = (2 * 12 * 2000 * 0.95) / ell_area  # approx vein share of the leaf
    return LEAF_T * (1 - vein_frac) + VEIN_T * vein_frac


def test_two_phones_agree_and_match_truth():
    # "Phone A": warm cast, darker; "phone B": cool cast, brighter, stronger vignetting.
    rows = run_batch({
        "phoneA_leaf.jpg": make_scene(0.70, cast=(1.0, 0.93, 0.78), vignette=0.30, seed=1),
        "phoneB_leaf.jpg": make_scene(0.88, cast=(0.82, 0.95, 1.0), vignette=0.45, seed=2),
    })
    a, b = rows["phoneA_leaf.jpg"], rows["phoneB_leaf.jpg"]
    for r in (a, b):
        assert r["status"] in ("PASS", "WARN"), r
        assert abs(float(r["mm_per_px"]) - MM_PER_PX) / MM_PER_PX < 0.02, r["mm_per_px"]
        assert np.all(np.abs(leaf_T(r) - expected_mean_T()) < 0.02), (leaf_T(r), expected_mean_T())
        true_area = np.pi * 1000 * 650 * MM_PER_PX ** 2
        assert abs(float(r["leaf_area_mm2"]) - true_area) / true_area < 0.03, r["leaf_area_mm2"]
        # Ellipse 2000 x 1300 px at 0.05 mm/px -> 100 x 65 mm.
        assert abs(float(r["leaf_length_mm"]) - 100) / 100 < 0.02, r["leaf_length_mm"]
        assert abs(float(r["leaf_width_mm"]) - 65) / 65 < 0.02, r["leaf_width_mm"]
    assert np.all(np.abs(leaf_T(a) - leaf_T(b)) < 0.01), (leaf_T(a), leaf_T(b))


def test_overexposed_diffuser_fails():
    rows = run_batch({"hot.jpg": make_scene(1.6)})
    assert rows["hot.jpg"]["status"] == "FAIL", rows["hot.jpg"]
    assert "overexposed" in rows["hot.jpg"]["notes"]


def test_blank_frame_path():
    rows = run_batch({
        "blank.jpg": make_scene(0.75, leaf=False, seed=3),
        "leaf1.jpg": make_scene(0.75, seed=4),
    })
    r = rows["leaf1.jpg"]
    assert r["used_blank"] == "True", r
    assert np.all(np.abs(leaf_T(r) - expected_mean_T()) < 0.02), leaf_T(r)


if __name__ == "__main__":
    for t in (test_two_phones_agree_and_match_truth, test_overexposed_diffuser_fails, test_blank_frame_path):
        t()
        print(f"OK  {t.__name__}")
