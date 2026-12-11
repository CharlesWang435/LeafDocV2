import csv
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np

import sys
# Usage: python plot_brightness.py RUN_DIR [TITLE]   (RUN_DIR holds analysis_dng/metrics.csv)
D = Path(sys.argv[1])
TITLE = sys.argv[2] if len(sys.argv) > 2 else "LeafStudio light: brightness vs time"
rows = list(csv.DictReader(open(D / "analysis_dng" / "metrics.csv")))
t = np.array([float(r["min"]) for r in rows])
L = 100 * np.array([float(r["lum_rel"]) for r in rows])
band = np.array([float(r["banding_pct"]) for r in rows])

BLUE, INK, INK2, GRID = "#257de0", "#191919", "#666666", "#e6e6e6"
plt.rcParams.update({"font.size": 11, "axes.edgecolor": GRID, "axes.labelcolor": INK2,
                     "xtick.color": INK2, "ytick.color": INK2})
fig, ax = plt.subplots(figsize=(11, 5.6), dpi=150)
fig.patch.set_facecolor("white")

flick = t[np.argmax(band > 5)] if (band > 5).any() else None  # banding score > 5 % = striped frames
if flick is not None:
    ax.axvspan(flick, t[-1] + 0.5, color="#f2f2f2", zorder=0, lw=0)
ax.plot(t, L, color=BLUE, lw=2, zorder=3)
ax.scatter(t, L, s=9, color=BLUE, zorder=4, edgecolors="white", linewidths=0.6)

ax.set_xlim(0, t[-1] + 0.5)
ax.set_ylim(0, 105)
ax.xaxis.set_major_locator(matplotlib.ticker.MaxNLocator(integer=True))
ax.set_yticks(np.arange(0, 101, 20))
ax.yaxis.set_major_formatter(matplotlib.ticker.FuncFormatter(lambda v, _: f"{v:.0f} %"))
ax.grid(axis="y", color=GRID, lw=0.8)
ax.set_axisbelow(True)
for s in ("top", "right", "left"):
    ax.spines[s].set_visible(False)
ax.tick_params(length=0)
ax.set_xlabel("Minutes since first lit frame")
ax.set_ylabel("Brightness, % of first frame")

def note(x, y, text, dx, dy, ha="left"):
    ax.annotate(text, (x, y), xytext=(x + dx, y + dy), ha=ha, va="center", color=INK, fontsize=10,
                arrowprops=dict(arrowstyle="-", color=INK2, lw=0.8))

i = lambda m: int(np.argmin(abs(t - m)))
if flick is not None:
    note(flick, L[i(flick)], f"Flicker starts at {flick:.1f} min ({L[i(flick)]:.0f} %)", 0.08 * t[-1], 14)
    ax.text(t[-1] + 0.3, 97, "Flickering\n(striped frames)", ha="right", va="top", color=INK2, fontsize=10)
ax.text(t[-1], L[-1] + 3, f"{L[-1]:.1f} %", ha="right", va="bottom", color=INK, fontsize=10)

fig.suptitle(TITLE,
             x=0.06, ha="left", fontsize=13, color=INK, fontweight="bold")
ax.set_title("Empty-box brightness from locked-exposure photos (1 = first lit frame)",
             loc="left", fontsize=10, color=INK2)
fig.tight_layout()
out = D / "brightness_vs_time.png"
fig.savefig(out, facecolor="white")
print(out)
