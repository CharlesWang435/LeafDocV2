"""Drive the LeafStudio app over adb: capture + export the empty lit box every INTERVAL s,
pull each new photo, and re-run the dimming analysis as the test goes.

    python auto_capture.py OUT_DIR [--interval 30] [--hours 4] [--serial SERIAL]

Stops on: --hours elapsed, brightness < --stop-frac of the first shot for 3 shots in a row,
5 dark/failed shots in a row, or Ctrl+C. Restores the phone's stay-awake setting on exit.
"""
from __future__ import annotations

import argparse
import csv
import re
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path

PKG = "com.leafdoc.app.studio"
PHONE_DIR = "/sdcard/Pictures/LeafStudio"  # was Pictures/LeafDoc before the 2026-12-11 rename
HERE = Path(__file__).resolve().parent
SERIAL = None


def adb(*args, timeout=60, check=True) -> str:
    cmd = ["adb"] + (["-s", SERIAL] if SERIAL else []) + list(args)
    r = subprocess.run(cmd, capture_output=True, timeout=timeout)
    out = r.stdout.decode("utf-8", "replace")
    if check and r.returncode != 0:
        raise RuntimeError(f"{' '.join(args)}: {r.stderr.decode('utf-8', 'replace').strip()}")
    return out


def ui_nodes() -> list[dict]:
    adb("shell", "uiautomator", "dump", "/sdcard/ui_dump.xml", timeout=30)
    xml = adb("exec-out", "cat", "/sdcard/ui_dump.xml")
    nodes = []
    for m in re.finditer(r"<node [^>]*>", xml):
        s = m.group(0)
        get = lambda k: (re.search(k + r'="([^"]*)"', s) or [None, ""])[1]
        b = re.findall(r"\d+", get("bounds"))
        if len(b) == 4:
            x0, y0, x1, y1 = map(int, b)
            nodes.append(dict(text=get("text"), desc=get("content-desc"), pkg=get("package"),
                              enabled=get("enabled") == "true", cx=(x0 + x1) // 2, cy=(y0 + y1) // 2))
    return nodes


def find(nodes, text=None, desc=None):
    for n in nodes:
        if (text and n["text"] == text) or (desc and n["desc"] == desc):
            return n
    return None


def tap(n):
    adb("shell", "input", "tap", str(n["cx"]), str(n["cy"]))


def ensure_app(nodes):
    if any(n["pkg"] == PKG for n in nodes):
        return nodes
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(4)
    return ui_nodes()


def wait_for(pred, timeout=40, step=1.0):
    t_end = time.time() + timeout
    while time.time() < t_end:
        nodes = ui_nodes()
        hit = pred(nodes)
        if hit:
            return hit, nodes
        time.sleep(step)
    return None, None


def phone_files() -> set[str]:
    out = adb("shell", "ls", PHONE_DIR, check=False)
    return {l.strip() for l in out.splitlines() if l.strip()}


CAPTURE_XY = None  # cached after the first successful cycle: skips one UI dump per shot


def capture_once() -> str:
    """Returns 'ok' or a failure reason."""
    global CAPTURE_XY
    if CAPTURE_XY:
        adb("shell", "input", "tap", *map(str, CAPTURE_XY))
        exp, _ = wait_for(lambda ns: (lambda e: e if e and e["enabled"] else None)(find(ns, text="Export")), 45, 0.3)
        if exp:
            tap(exp)
            back, _ = wait_for(lambda ns: find(ns, desc="Capture"), 60, 0.3)
            if back:
                return "ok"
        CAPTURE_XY = None  # fall through to the careful path next time
        return "fast path failed"
    adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    nodes = ensure_app(ui_nodes())
    # Clear a leftover review screen first.
    exp = find(nodes, text="Export")
    if not exp:
        cap = find(nodes, desc="Capture")
        if not cap:
            return "shutter not on screen"
        tap(cap)
        exp, _ = wait_for(lambda ns: (lambda e: e if e and e["enabled"] else None)(find(ns, text="Export")), 45)
        if not exp:
            return "review screen did not appear"
    tap(exp)
    back, _ = wait_for(lambda ns: find(ns, desc="Capture"), 60, 0.3)
    if back:
        CAPTURE_XY = (back["cx"], back["cy"])
    return "ok" if back else "export did not finish"


def main() -> int:
    global SERIAL
    ap = argparse.ArgumentParser()
    ap.add_argument("out", type=Path)
    ap.add_argument("--interval", type=float, default=30)
    ap.add_argument("--hours", type=float, default=4)
    ap.add_argument("--serial")
    ap.add_argument("--stop-frac", type=float, default=0.15)
    a = ap.parse_args()
    SERIAL = a.serial
    a.out.mkdir(parents=True, exist_ok=True)
    log_path = a.out / "shots.csv"
    new_log = not log_path.exists()
    logf = open(log_path, "a", newline="")
    log = csv.writer(logf)
    if new_log:
        log.writerow(["pc_time", "status", "files"])

    old_stay = adb("shell", "settings", "get", "global", "stay_on_while_plugged_in").strip() or "0"
    adb("shell", "svc", "power", "stayon", "usb")
    seen = phone_files()
    t_start = time.time()
    fails = low = 0
    first_lum = None
    kind = "jpg"
    analysis = None
    try:
        while time.time() - t_start < a.hours * 3600:
            t_shot = time.time()
            try:
                status = capture_once()
            except Exception as e:  # noqa: BLE001
                status = f"error: {e}"
            now = phone_files()
            new = sorted(now - seen)
            seen = now
            for f in new:
                if "_calibrated" in f:
                    continue
                adb("pull", "-a", f"{PHONE_DIR}/{f}", str(a.out / f), timeout=120)
                if f.lower().endswith(".dng"):
                    kind = "dng"
            log.writerow([datetime.fromtimestamp(t_shot).isoformat(timespec="seconds"), status, " ".join(new)])
            logf.flush()
            # Re-analyse (cached; only new shots cost time).
            # Non-blocking: start a new analysis only when the previous one has finished.
            if analysis is None or analysis.poll() is not None:
                analysis = subprocess.Popen([sys.executable, str(HERE / "battery_dimming.py"), str(a.out), "--kind", kind, "-q"],
                                            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            m_csv = a.out / f"analysis_{kind}" / "metrics.csv"
            last = None
            if m_csv.exists():
                rows = list(csv.DictReader(open(m_csv)))
                if rows:
                    last = rows[-1]
            lum_rel = float(last["lum_rel"]) if last else None
            print(f"[{datetime.now():%H:%M:%S}] {status}; new={len(new)}; "
                  + (f"latest analysed {last['time'][11:19]}: brightness {100 * lum_rel:.1f} %, band {float(last['banding_pct']):.2f} %" if last else "no metrics"),
                  flush=True)
            fails = fails + 1 if (status != "ok" or not new) else 0
            low = low + 1 if (lum_rel is not None and lum_rel < a.stop_frac) else 0
            if fails >= 5:
                print("stopping: 5 failed shots in a row"); break
            if low >= 6:
                print("stopping: light below stop level for 3 shots"); break
            time.sleep(max(0.0, a.interval - (time.time() - t_shot)))
    except KeyboardInterrupt:
        print("stopped by user")
    finally:
        adb("shell", "settings", "put", "global", "stay_on_while_plugged_in", old_stay, check=False)
        if analysis is not None:
            analysis.wait()
        logf.close()
        subprocess.run([sys.executable, str(HERE / "battery_dimming.py"), str(a.out), "--kind", kind])
    return 0


if __name__ == "__main__":
    sys.exit(main())
