"""Tiny adb UI helper: python ui.py dump | tap TEXT_OR_DESC [nth] | shot NAME"""
import re
import subprocess
import sys
from pathlib import Path

import cv2

HERE = Path(__file__).resolve().parent


def adb(*a):
    return subprocess.run(["adb", *a], capture_output=True).stdout.decode("utf-8", "replace")


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    x = adb("exec-out", "cat", "/sdcard/ui.xml")
    out = []
    for m in re.finditer(r"<node [^>]*>", x):
        s = m.group(0)
        g = lambda k: (re.search(k + r'="([^"]*)"', s) or [None, ""])[1]
        b = list(map(int, re.findall(r"\d+", g("bounds"))))
        out.append((g("text"), g("content-desc"), b, g("selected"), g("checked")))
    return out


cmd = sys.argv[1]
if cmd == "dump":
    for t, d, b, sel, chk in nodes():
        if t or d:
            print(f"{t!r:20} {d!r:24} {b} sel={sel} chk={chk}")
elif cmd == "tap":
    want, nth = sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 0
    hits = [b for t, d, b, *_ in nodes() if want in (t, d)]
    if len(hits) <= nth:
        print("NOT FOUND", want); sys.exit(1)
    b = hits[nth]
    adb("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
    print("tapped", want, b)
elif cmd == "shot":
    adb("shell", "screencap", "-p", "/sdcard/sc.png")
    p = HERE / f"{sys.argv[2]}.png"
    adb("pull", "/sdcard/sc.png", str(p))
    i = cv2.imread(str(p))
    cv2.imwrite(str(HERE / f"{sys.argv[2]}s.png"), cv2.resize(i, None, fx=0.4, fy=0.4))
