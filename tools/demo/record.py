#!/usr/bin/env python3
"""Drives PicSift on an emulator or phone over adb and captures screenshots and clips.

Meant for a throwaway emulator: it fills the gallery with sample files and moves some to the trash.

    python3 tools/demo/record.py <sample-gallery-dir> <output-dir> <debug.apk>
"""
import re
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET
from pathlib import Path

PKG = "com.raef.picsift.debug"
ACTIVITY = f"{PKG}/com.raef.picsift.MainActivity"

GALLERY, OUT, APK = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3]
OUT.mkdir(parents=True, exist_ok=True)
failures = []


def adb(*args, check=True, binary=False):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=180)
    if check and r.returncode:
        raise RuntimeError(f"adb {' '.join(args)}: {r.stderr.decode(errors='replace')}")
    return r.stdout if binary else r.stdout.decode(errors="replace")


def sh(command, check=True):
    return adb("shell", command, check=check)


def nodes():
    for _ in range(4):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml", check=False)
        xml = sh("cat /sdcard/ui.xml", check=False)
        if "<hierarchy" in xml:
            out = []
            for n in ET.fromstring(xml[xml.index("<?xml") if "<?xml" in xml else 0:]).iter("node"):
                label = n.get("text") or n.get("content-desc")
                if label:
                    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
                    out.append((label, (x1 + x2) // 2, (y1 + y2) // 2))
            if any("isn't responding" in label for label, _, _ in out):
                wait = next((n for n in out if n[0] == "Wait"), None)
                if wait:
                    sh(f"input tap {wait[1]} {wait[2]}")
                    time.sleep(3)
                    continue
            return out
        time.sleep(1)
    return []


def find(pattern, tries=6):
    for _ in range(tries):
        for label, x, y in nodes():
            if re.search(pattern, label):
                return x, y
        time.sleep(1)
    raise RuntimeError(f"not on screen: {pattern!r}; visible: {[n[0] for n in nodes()]}")


def tap(pattern, wait=1.5):
    x, y = find(pattern)
    sh(f"input tap {x} {y}")
    time.sleep(wait)


def shot(name, wait=0.8):
    time.sleep(wait)
    (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True))
    print("shot", name, flush=True)


def swipe(direction, wait=1.3):
    paths = {"keep": "250 1100 950 1100", "delete": "830 1100 130 1100", "skip": "540 1300 540 450"}
    sh(f"input swipe {paths[direction]} 260")
    time.sleep(wait)


def held_drag(name, x, y):
    """Holds a card part-way through a swipe, so the decision badge can be captured."""
    sh("input motionevent DOWN 540 1100")
    for i in range(1, 9):
        sh(f"input motionevent MOVE {540 + (x - 540) * i // 8} {1100 + (y - 1100) * i // 8}")
    shot(name)
    sh("input motionevent MOVE 540 1100")
    sh("input motionevent UP 540 1100")
    time.sleep(1)


class Clip:
    def __init__(self, name):
        self.name = name

    def __enter__(self):
        self.proc = subprocess.Popen(
            ["adb", "shell", "screenrecord", "--size", "720x1600", "--bit-rate", "8000000", f"/data/local/tmp/{self.name}.mp4"])
        time.sleep(1.5)

    def __exit__(self, *exc):
        sh("pkill -INT screenrecord", check=False)
        self.proc.wait(timeout=30)
        time.sleep(1)
        adb("pull", f"/data/local/tmp/{self.name}.mp4", str(OUT / f"{self.name}.mp4"), check=False)
        return False


def step(title, fn):
    print(f"== {title}", flush=True)
    try:
        fn()
    except Exception as e:  # keep going, so one missed tap does not lose every capture
        failures.append(f"{title}: {e}")
        traceback.print_exc()
        shot(f"failed-{len(failures)}")


def setup():
    # A software-rendered emulator is slow enough just after boot for Android to report its own UI as
    # hung. Keep those system dialogs off the screen and give it a moment to settle.
    sh("settings put global hide_error_dialogs 1")
    sh("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS", check=False)
    time.sleep(60)
    adb("install", "-r", APK)
    sh("mkdir -p /sdcard/DCIM/Camera")
    for f in sorted(GALLERY.iterdir()):
        adb("push", str(f), f"/sdcard/DCIM/Camera/{f.name}")
    sh("content call --uri content://media --method scan_volume --arg external_primary")
    sh("settings put global sysui_demo_allowed 1")
    demo = "am broadcast -a com.android.systemui.demo -e command "
    sh(demo + "enter")
    sh(demo + "clock -e hhmm 1000")
    sh(demo + "battery -e level 100 -e plugged false")
    sh(demo + "network -e wifi show -e level 4 -e mobile hide")
    sh(demo + "notifications -e visible false")


def onboarding():
    sh(f"am start -W -n {ACTIVITY}")
    time.sleep(6)
    shot("welcome", 0)
    # The welcome animation never goes idle, which uiautomator needs; tap the button by position if so.
    try:
        tap("Get started", 2)
    except RuntimeError:
        sh("input tap 540 2180")
        time.sleep(2)
    shot("permission")
    for p in ("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO"):
        sh(f"pm grant {PKG} android.permission.{p}")
    sh(f"am force-stop {PKG}")
    sh(f"am start -W -n {ACTIVITY}")
    time.sleep(8)
    shot("months")


def home():
    """Back to the month grid from wherever an earlier step stopped. Decisions are kept by the app."""
    sh(f"am force-stop {PKG}")
    sh(f"am start -W -n {ACTIVITY}")
    time.sleep(8)


def sweep():
    with Clip("sweep"):
        tap("^Nov 2026$", 3)
        shot("sweep")
        swipe("keep", 3)
        shot("video", 1)
        swipe("keep")
        held_drag("swipe-keep", 900, 1100)
        swipe("keep")
        held_drag("swipe-delete", 180, 1100)
        swipe("delete")
        for d in ("delete", "keep", "keep", "delete", "keep"):
            swipe(d)
        shot("filmstrip")
        # A slow emulator drops the odd swipe, so carry on until the month really is finished.
        for d in ("delete", "keep") * 4:
            if any(label == "Month complete" for label, _, _ in nodes()):
                break
            swipe(d)
        find("^Month complete$")
        shot("complete", 1.5)
    with Clip("review"):
        tap("Review what gets deleted", 3)
        shot("review")
        tap(r"Move \d+ items to Trash", 3)
        shot("system-confirm")
        tap("(?i)^allow$", 4)
        shot("trashed")
    home()
    shot("months-progress")


def trim():
    home()
    tap("^Sep 2026$", 3)
    swipe("keep", 3)
    with Clip("trim"):
        tap("✂", 4)
        _, y = find("^TRIM$")
        strip = y + 135
        shot("trim-open")
        sh(f"input swipe 1020 {strip} 560 {strip} 1200")
        time.sleep(2)
        shot("trim")
        tap("^2x$", 2)
        shot("trim-speed")
        tap("Save edit in background", 2)
        shot("trim-queued", 0)
    for _ in range(40):
        made = sh("ls /sdcard/Movies/PicSift", check=False).strip()
        if made.endswith(".mp4"):
            print("trim export:", made)
            adb("pull", f"/sdcard/Movies/PicSift/{made.splitlines()[-1]}", str(OUT / "trimmed-output.mp4"))
            return
        time.sleep(3)
    raise RuntimeError("no trimmed file appeared in Movies/PicSift")


def collage():
    home()
    tap("^Oct 2026$", 3)
    for i in range(3):
        tap("⊕", 1)
        swipe("keep", 2)
    shot("collage-tray")
    tap("^Create$", 6)
    made = sh("ls /sdcard/Pictures/PicSift", check=False).split()
    if not made:
        raise RuntimeError("no collage in Pictures/PicSift")
    adb("pull", f"/sdcard/Pictures/PicSift/{made[-1]}", str(OUT / "collage-output.jpg"))
    print("collage:", made[-1])


def privacy():
    tap("^◯$", 2)
    shot("privacy")
    tap("^◑$", 1)


for title, fn in [("setup", setup), ("onboarding", onboarding), ("sweep and review", sweep),
                  ("trim", trim), ("collage", collage), ("privacy mode", privacy)]:
    step(title, fn)

(OUT / "report.txt").write_text("\n".join(failures) or "all steps passed")
print("REPORT:", (OUT / "report.txt").read_text())
sh(f"logcat -d -b crash | tail -40", check=False)
(OUT / "crash.txt").write_text(sh("logcat -d -b crash | tail -60", check=False))
