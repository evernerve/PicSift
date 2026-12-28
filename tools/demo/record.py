#!/usr/bin/env python3
"""Drives PicSift on an emulator or phone over adb and captures every screen.

Meant for a throwaway emulator: it fills the gallery with sample files and moves some to the trash.

    python3 tools/demo/record.py <sample-gallery-dir> <output-dir> <debug.apk> [step ...]

Name steps, such as trim, to run only those after the setup.
"""
import re
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET
from pathlib import Path

PKG = "com.evernerve.picsift"
ACTIVITY = f"{PKG}/com.evernerve.picsift.MainActivity"

GALLERY, OUT, APK = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3]
OUT.mkdir(parents=True, exist_ok=True)
failures = []
before = {}


def adb(*args, check=True, binary=False):
    # A freshly started emulator sometimes swallows a command, so a hanging one gets a second chance.
    try:
        r = subprocess.run(["adb", *args], capture_output=True, timeout=120)
    except subprocess.TimeoutExpired:
        r = subprocess.run(["adb", *args], capture_output=True, timeout=240)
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


def open_month(name, year=None):
    """From the grid, scrolling down to the month if it is not on screen."""
    reached = year is None
    for _ in range(12):
        visible = nodes()
        top = next((y for label, _, y in visible if label == str(year)), 0)
        reached = reached or top > 0
        for label, x, y in visible:
            if reached and re.search(f"^{name}", label) and top <= y < 2200:
                sh(f"input tap {x} {y}")
                time.sleep(3)
                return
        sh("input swipe 540 1900 540 1100 500")
        time.sleep(1.5)
    raise RuntimeError(f"no month {name}")


def taken_month(pattern):
    """The month Android files a saved picture under."""
    for _ in range(30):
        row = sh(f"content query --uri content://media/external/images/media --projection datetaken --where \"_display_name LIKE '{pattern}'\"")
        if "datetaken=" in row:
            break
        time.sleep(3)
    else:
        print(sh("logcat -d | grep -iE 'picsift|MetadataRetriever|FrameDecoder|ExifInterface' | tail -80", check=False))
        raise RuntimeError(f"no saved picture matches {pattern}")
    print("taken:", pattern, row.strip())
    return time.strftime("%Y-%m", time.gmtime(int(re.search(r"datetaken=(\d+)", row)[1]) / 1000))


def library():
    """Every photo and video as Android's media library lists it: id -> (name, added, modified, taken)."""
    rows = sh("content query --uri content://media/external/file --projection _id:_display_name:date_added:date_modified:datetaken "
              "--where 'media_type IN (1,3)'")
    return {int(m[1]): m.groups()[1:] for m in re.finditer(
        r"_id=(\d+), _display_name=(.*?), date_added=(\w+), date_modified=(\w+), datetaken=(\w+)", rows)}


def untouched():
    """Other apps sort by these dates, so using PicSift must not change them for any photo already there."""
    now = library()
    gone = sorted(set(before) - set(now))
    changed = {i: (before[i], now[i]) for i in before if i in now and before[i] != now[i]}
    print("LIBRARY before:", len(before), "after:", len(now), "in trash:", len(gone), "changed:", changed)
    for i in sorted(set(now) - set(before)):
        print("LIBRARY new:", now[i])
    # Bringing a photo back from the trash should not move it either.
    for i in gone:
        sh(f"content update --uri content://media/external/file/{i} --bind is_trashed:i:0", check=False)
    back = library()
    print("LIBRARY restored:", [(before[i], back.get(i)) for i in gone])
    if changed:
        raise RuntimeError(f"dates changed for {len(changed)} files")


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


def step(title, fn):
    print(f"== {title}", flush=True)
    try:
        fn()
    except Exception as e:  # keep going, so one missed tap does not lose every capture
        failures.append(f"{title}: {e}")
        traceback.print_exc()
        try:
            shot(f"failed-{len(failures)}")
        except RuntimeError:  # the emulator itself is gone
            print("".join((OUT / "logcat.txt").read_text(errors="replace").splitlines(True)[-80:]))
            raise


def setup():
    # A software-rendered emulator is slow enough just after boot for Android to report its own UI as
    # hung. Keep those system dialogs off the screen and give it a moment to settle.
    sh("settings put global hide_error_dialogs 1")
    subprocess.Popen(["adb", "logcat", "-v", "time"], stdout=(OUT / "logcat.txt").open("w"), stderr=subprocess.DEVNULL)
    sh("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS", check=False)
    time.sleep(60)
    adb("install", "-r", APK)
    for f in sorted(p for p in GALLERY.rglob("*") if p.is_file()):
        folder = f.parent.name if f.parent != GALLERY else ""
        target = {"": "DCIM/Camera", "Download": "Download"}.get(folder, f"Pictures/{folder}")
        adb("push", str(f), f"/sdcard/{target}/{f.name}")
    sh("content call --uri content://media --method scan_volume --arg external_primary")
    global before
    before = library()
    print("LIBRARY at start:", len(before), next(iter(before.values()), None))
    sh("settings put global sysui_demo_allowed 1")
    demo = "am broadcast -a com.android.systemui.demo -e command "
    sh(demo + "enter")
    sh(demo + "clock -e hhmm 1000")
    sh(demo + "battery -e level 100 -e plugged false")
    sh(demo + "network -e wifi show -e level 4 -e mobile hide")
    sh(demo + "notifications -e visible false")
    sh(f"am start -W -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:{PKG}")
    shot("app-info", 4)
    sh("input keyevent HOME")
    time.sleep(2)
    sh("input swipe 540 1900 540 500 300")
    shot("app-drawer", 3)


def onboarding():
    sh(f"am start -W -n {ACTIVITY}")
    time.sleep(6)
    shot("welcome", 0)
    # The welcome animation never goes idle, which uiautomator needs; tap the button by position if so.
    try:
        tap("Get started", 2)
    except RuntimeError:
        sh("input tap 540 2115")
        time.sleep(2)
    shot("permission")
    for p in ("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO"):
        sh(f"pm grant {PKG} android.permission.{p}")
    sh(f"am force-stop {PKG}")
    sh(f"am start -W -n {ACTIVITY}")
    time.sleep(8)
    shot("months")
    tap("^View options$", 2)
    shot("view-options")
    sh("input keyevent BACK")
    time.sleep(1)


def home():
    """Back to the month grid from wherever an earlier step stopped. Decisions are kept by the app."""
    sh(f"am force-stop {PKG}")
    sh(f"am start -W -n {ACTIVITY}")
    time.sleep(8)


def position():
    """How many cards into the month the app says it is."""
    match = next(filter(None, (re.match(r"(\d+) of \d+", n[0]) for n in nodes())), None)
    return int(match[1]) if match else None


def sweep():
    open_month("November")
    held_drag_at = {3: ("swipe-keep", 900, 1100), 5: ("swipe-delete", 180, 1100), 7: ("swipe-skip", 540, 700)}
    plan = ["keep", "keep", "delete", "keep", "delete", "keep", "keep", "delete", "keep", "delete"]
    for number, decision in enumerate(plan, start=1):
        shot(f"card-{number:02}", 1.5)
        if number in held_drag_at:
            held_drag(*held_drag_at[number])
        for _ in range(4):  # a slow emulator drops the odd swipe
            swipe(decision, 2)
            if position() != number:
                break
    find(r"sifted\.$")
    shot("complete", 1.5)
    tap(r"^Review \d+", 3)
    shot("review")
    x, y = find(r"^\d+ to delete$")
    sh(f"input swipe {x} {y + 330} {x} {y + 330} 900")
    shot("review-large", 1.5)
    tap("^Close$")
    sh(f"input tap {x} {y + 330}")
    shot("review-kept", 1)
    tap("^Undo$")
    tap(r"^Move \d+ to trash", 3)
    shot("system-confirm")
    tap("(?i)^allow$", 4)
    shot("trashed")
    home()
    shot("months-progress")
    tap("^Videos$", 2)
    shot("months-videos")


def keep_card(number):
    """Swipes the card away, again if the slow emulator dropped the gesture."""
    for _ in range(4):
        swipe("keep", 2)
        if position() != number:
            return
    raise RuntimeError(f"card {number} did not move")


def scrub():
    """Drags along the timeline of the video on screen, which must not move the card."""
    tap("^Pause$", 1)  # or it plays on, and round again, while the screen is read
    x, y = find("^Position in the video$")
    sh(f"input swipe {x - 200} {y} {x + 250} {y} 700")
    time.sleep(1)
    times = [n[0] for n in nodes() if re.match(r"\d+:\d\d$", n[0])]
    print("times on screen after scrubbing:", times)
    if not {"0:09", "0:10", "0:11"} & set(times):
        raise RuntimeError(f"the timeline did not follow the drag: {times}")


def trim():
    home()
    open_month("September")
    keep_card(1)
    shot("video-playing", 2)
    card = position()
    scrub()
    shot("video-scrubbed", 0)
    if position() != card:
        raise RuntimeError("dragging the timeline moved the card")
    tap("^2x$|^Play twice as fast$", 1)
    tap("^Play$", 2)
    shot("video-fast", 0)
    tap("^Trim video$", 4)
    _, y = find("^(Pause|Play)$")
    strip = y + 189
    shot("trim-open")
    # Quick, and from the screen edge, where Android listens for its back gesture.
    sh(f"input swipe 1010 {strip} 560 {strip} 300")
    time.sleep(2)
    shot("trim")
    tap("^2x$", 2)
    shot("trim-speed")
    tap("^480p$", 2)
    shot("trim-size")
    tap("^Save this frame as a photo$", 1)
    print("on screen after saving a frame:", [n[0] for n in nodes()])
    shot("trim-frame", 0)
    tap("^Save edit$", 2)
    shot("trim-queued", 0)
    for _ in range(60):
        made = sh("ls /sdcard/Movies/PicSift", check=False).strip()
        if made.endswith(".mp4"):
            print("trim export:", made)
            adb("pull", f"/sdcard/Movies/PicSift/{made.splitlines()[-1]}", "/tmp/trimmed.mp4")
            print("PROBE", subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration,size:stream=width,height", "-of",
                                           "csv=p=0", "/tmp/trimmed.mp4"], capture_output=True, text=True).stdout)
            if taken_month("%frame%") != "2026-09":
                raise RuntimeError("the saved frame is filed under the wrong month")
            return
        time.sleep(3)
    raise RuntimeError("no trimmed file appeared in Movies/PicSift")


def collage():
    home()
    open_month("October")
    for number in range(1, 4):
        tap("^Add to collage$", 1.5)
        keep_card(number)
    shot("collage-tray")
    tap("^Create collage", 10)
    made = [f for f in sh("ls /sdcard/Pictures/PicSift", check=False).split() if "collage" in f]
    if not made:
        raise RuntimeError("no collage in Pictures/PicSift")
    adb("pull", f"/sdcard/Pictures/PicSift/{made[-1]}", str(OUT / "collage-output.jpg"))
    size = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "stream=width,height", "-of", "csv=p=0",
                           str(OUT / "collage-output.jpg")], capture_output=True, text=True).stdout.strip()
    print("collage:", made[-1], size)
    width, height = map(int, size.split(","))
    if width >= height:
        raise RuntimeError(f"three upright photos made a {size} collage")
    if taken_month("%collage%") != "2026-10":
        raise RuntimeError("the collage is filed under the wrong month")


def videos():
    home()
    tap("^Big videos$", 4)
    shot("videos")
    # A video replaced by its trimmed copy is already marked.
    def marked():
        return next((int(m[1]) for n in nodes() if (m := re.match(r"Move (\d+) to trash", n[0]))), 0)
    already = marked()
    size = r"^\d+ (MB|KB)$"
    tap(size, 2)
    shot("videos-marked")
    x, y = find(size)
    sh(f"input tap {x} {y}")
    time.sleep(2)
    if marked() != already:
        raise RuntimeError("a second tap did not take the mark back")
    sh(f"input swipe {x} {y} {x} {y} 900")
    time.sleep(3)
    shot("videos-watching")
    scrub()
    tap("^Keep$", 3)
    shot("videos-next")
    tap("^Undo the last choice$", 3)
    tap("^Delete$", 3)
    if any(n[0] == "Back to the list" for n in nodes()):
        tap("^Back to the list$", 2)
    shot("videos-ready")
    tap(f"^Move {already + 1} to trash", 3)
    tap("(?i)^allow$", 4)
    find(r"cleared\.$")
    shot("videos-cleared")


def reminder_jobs():
    return re.findall(r"JOB #u0a\d+/(\d+): \S+ " + re.escape(PKG), sh("dumpsys jobscheduler"))


def daily():
    home()
    tap("^View options$", 2)
    tap("^Remind me every day$", 3)
    shot("reminder-permission")
    tap("(?i)^allow$", 2)
    find("^19:00$")
    shot("reminder-on")
    sh("input keyevent BACK")
    time.sleep(1)
    sh("input keyevent HOME")
    jobs = reminder_jobs()
    print("reminder jobs:", jobs)
    if len(jobs) != 1:
        raise RuntimeError(f"expected one booked reminder, found {jobs}")
    print(sh(f"cmd jobscheduler run -f {PKG} {jobs[0]}", check=False))
    time.sleep(8)
    sh("cmd statusbar expand-notifications")
    shot("reminder", 3)
    tap("then you are done", 5)
    shot("daily")
    if position() != 1:
        raise RuntimeError(f"the reminder did not open today's ten: {[n[0] for n in nodes()]}")
    for _ in range(40):
        if any(n[0] == "Done for today." for n in nodes()):
            break
        swipe("keep", 2)
    else:
        raise RuntimeError("today's ten did not end")
    find(r"^Done for today\.$")
    shot("daily-done", 1.5)
    again = reminder_jobs()
    print("reminder jobs after the run:", again)
    if len(again) != 1:
        raise RuntimeError("the next reminder was not booked")
    home()
    find("^Done today$")
    shot("months-daily-done")


def more():
    """Today's ten all thrown away, reviewed and cleared, and then another ten."""
    home()
    tap("^(Today's \\d+|Done today)$", 4)
    if any(re.match(r"Sift \d+ more$", n[0]) for n in nodes()):
        tap(r"^Sift \d+ more$", 4)
    for _ in range(14):
        if any(n[0] == "Done for today." for n in nodes()):
            break
        tap("^Delete$", 1.5)
    shot("more-asked", 1.5)
    tap(r"^Review \d+ to delete$", 3)
    shot("more-review")
    tap(r"^Move \d+ to trash", 3)
    tap("(?i)^allow$", 5)
    # It goes back by itself.
    find("^Done for today\\.$")
    shot("more-cleared")
    if any(re.match("Review", n[0]) for n in nodes()):
        raise RuntimeError("there should be nothing left to review")
    tap(r"^Sift \d+ more$", 4)
    if position() != 1:
        raise RuntimeError(f"another ten should start: {[n[0] for n in nodes()]}")
    shot("more-next")


def refused():
    """A photo that Android is allowed to move but cannot, because the file is locked."""
    adb("root")
    time.sleep(3)
    adb("wait-for-device")
    found = sh("find /sdcard/ -name 'IMG-20250701-WA0000.jpg'").splitlines()[0]
    locked = "'/data/media/0/" + found.removeprefix("/sdcard/") + "'"
    sh(f"chattr +i {locked}")
    try:
        home()
        tap("^Quick piles$", 3)
        tap("^From chats$", 3)
        tap("^Mark all$", 2)
        tap(r"^Move \d+ to trash", 3)
        tap("(?i)^allow$", 5)
        print("refused:", [n[0] for n in nodes()])
        shot("refused")
        find("^Android could not move one of them")
        tap("^Leave it and go on$", 2)
        if any(re.match(r"Move \d+ to trash", n[0]) for n in nodes()):
            raise RuntimeError("the leftover should be out of the way")
        shot("refused-left")
    finally:
        sh(f"chattr -i {locked}")


def odd():
    """Old photos in odd places and with odd names: does Android move each of them?"""
    from PIL import Image
    adb("root")
    time.sleep(3)
    adb("wait-for-device")
    photos = sorted(GALLERY.glob("*.jpg"))
    places = {
        "plain": "DCIM/Camera/odd-plain.jpg",
        "old WhatsApp folder": "WhatsApp/Media/WhatsApp Images/odd-whatsapp.jpg",
        "new WhatsApp folder": "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/odd-media.jpg",
        "own folder": "Snapchat/odd-snapchat.jpg",
        "top folder": "odd-top.jpg",
        "documents": "Documents/odd-documents.jpg",
        "music": "Music/odd-music.jpg",
        "long name": "Pictures/odd-" + "x" * 238 + ".jpg",
        "png inside": "Pictures/odd-png.jpg",
        "jpeg inside": "Pictures/odd-jpeg.png",
        "file gone": "Pictures/odd-gone.jpg",
        "read only": "Pictures/odd-readonly.jpg",
        "special": "Pictures/odd-(1) #100% ü 😀.jpg",
    }
    made = {}
    for number, (what, path) in enumerate(places.items()):
        local = OUT / "odd.bin"
        picture = Image.open(photos[number * len(photos) // len(places)]).convert("RGB").resize((800, 600))
        exif = Image.Exif()
        exif[306] = f"2003:03:{number + 1:02} 12:00:00"
        exif.get_ifd(0x8769)[36867] = exif[306]
        picture.save(local, "PNG" if what == "png inside" else "JPEG", exif=exif)
        sh(f"mkdir -p '/data/media/0/{path.rpartition('/')[0]}'")
        adb("push", str(local), "/data/local/tmp/odd.bin")
        sh(f"cp /data/local/tmp/odd.bin '/sdcard/{path}'; touch -d '2003-03-{number + 1:02} 12:00:00' '/sdcard/{path}'")
        sh(f"content call --uri content://media --method scan_file --arg '/storage/emulated/0/{path}'", check=False)
        row = sh("content query --uri content://media/external/file --projection _id:media_type:mime_type "
                 f"--where \"_data='/storage/emulated/0/{path}'\"", check=False).strip()
        print("ODD", what, row)
        if m := re.search(r"_id=(\d+), media_type=[13]", row):
            made[what] = int(m[1])
    (OUT / "odd.bin").unlink()
    sh("rm '/data/media/0/Pictures/odd-gone.jpg'; chmod 444 '/data/media/0/Pictures/odd-readonly.jpg'")
    home()
    open_month("March", 2003)
    for _ in range(30):
        if any(re.search(r"sifted\.$", n[0]) for n in nodes()):
            break
        tap("^Delete", 1.5)
    tap(r"^Review \d+", 3)
    shot("odd-review")
    sh("logcat -c")
    tap(r"^Move \d+ to trash", 3)
    tap("(?i)^allow$", 6)
    shot("odd-result")
    print("ODD SCREEN", [n[0] for n in nodes()])
    print(sh("logcat -d | grep -iE 'MediaProvider|PermissionActivity|trash' | tail -80", check=False))
    left = library()
    for what, number in made.items():
        print("ODD", what, "STILL THERE" if number in left else "moved")


def sdcard():
    """Photos on an SD card go to the trash as well."""
    sh("sm set-virtual-disk true")
    time.sleep(8)
    disk = next(d for d in sh("sm list-disks").split() if d.startswith("disk:"))
    sh(f"sm partition {disk} public")
    for _ in range(20):
        card = re.search(r"public:\S+ mounted (\S+)", sh("sm list-volumes public"))
        if card:
            break
        time.sleep(3)
    else:
        raise RuntimeError(f"no SD card: {sh('sm list-volumes all')}")
    card = card[1]
    names = ["card-1.jpg", "card-2.jpg", "card-3.jpg"]
    photos = sorted(GALLERY.glob("*.jpg"))
    from PIL import Image
    for number, name in enumerate(names):
        exif = Image.Exif()
        exif[306] = f"2004:03:{number + 1:02} 12:00:00"
        exif.get_ifd(0x8769)[36867] = exif[306]
        picture = Image.open(photos[number * len(photos) // len(names)]).convert("RGB").resize((800, 600))
        picture.save(OUT / name, exif=exif)
        sh(f"mkdir -p /storage/{card}/DCIM")
        adb("push", str(OUT / name), f"/storage/{card}/DCIM/{name}")
        # Android only believes the date inside a photo when the file is about as old.
        sh(f"touch -d '2004-03-{number + 1:02} 12:00:00' /storage/{card}/DCIM/{name}")
        (OUT / name).unlink()
    sh(f"content call --uri content://media --method scan_volume --arg {card.lower()}")
    where = "--where \"_display_name LIKE 'card-%'\""
    rows = sh(f"content query --uri content://media/external/images/media --projection _id:volume_name:datetaken:_data {where}")
    print("CARD", rows)
    ids = re.findall(r"_id=(\d+)", rows)
    if len(ids) != 3:
        raise RuntimeError(f"expected three photos on the card: {rows}")
    # Why the volume has to be named: Android refuses the first and moves the second.
    for volume in ("external", card.lower()):
        print("CARD as", volume, sh(f"content update --uri content://media/{volume}/images/media/{ids[0]} "
                                    "--bind is_trashed:i:1 2>&1", check=False)[:400])
        print("CARD left:", sh(f"content query --uri content://media/external/images/media --projection _id {where}"))
    home()
    open_month("March", 2004)
    for _ in range(10):
        if any(re.search(r"sifted\.$", n[0]) for n in nodes()):
            break
        tap("^Delete", 1.5)
    tap(r"^Review \d+", 3)
    shot("card-review")
    tap(r"^Move \d+ to trash", 3)
    tap("(?i)^allow$", 6)
    shot("card-result")
    print("CARD SCREEN", [n[0] for n in nodes()])
    left = sh(f"content query --uri content://media/external/images/media --projection _id {where}")
    if "_id=" in left:
        raise RuntimeError(f"still on the card: {left}")
    # The way back, together with a photo that another app threw away on the phone itself.
    phone = next(i for i, row in library().items() if row[0].startswith("IMG_2026"))
    was = library()[phone]
    sh(f"content update --uri content://media/external_primary/images/media/{phone} --bind is_trashed:i:1")
    home()
    tap("^View options$", 2)
    shot("trash-entry")
    tap("^Trash$", 3)
    shot("trash")
    print("TRASH", [n[0] for n in nodes()])
    find("^4 items in Android's trash")
    tap("^Mark all$", 1)
    shot("trash-marked")
    tap("^Bring back 4$", 3)
    shot("trash-question")
    tap("(?i)^allow$", 6)
    find("^Android's trash is empty")
    shot("trash-empty")
    rows = sh(f"content query --uri content://media/external/images/media --projection _id:datetaken:_data {where}")
    print("CARD back:", rows)
    if len(re.findall("_id=", rows)) != 3 or library().get(phone) != was:
        raise RuntimeError(f"not all came back as they were: {rows} {library().get(phone)} {was}")
    home()
    open_month("March", 2004)
    shot("card-back")
    print("CARD month:", [n[0] for n in nodes()])


def buttons():
    """The same decisions without a gesture: each button moves the card, undo brings it back."""
    home()
    open_month("August")
    for button in ("^Keep$", "^Delete$", "^Decide later$"):
        tap(button, 2)
    if position() != 4:
        raise RuntimeError(f"expected card 4, at {position()}")
    tap("^Undo$", 2)
    if position() != 3:
        raise RuntimeError(f"undo went to card {position()}")
    shot("undone")


def privacy():
    """Straight after the buttons, on the same card."""
    tap("^Turn privacy mode on$", 2)
    shot("privacy")
    tap("^Turn privacy mode off$", 1)


def scan():
    """Waits until the app has looked at every photo."""
    home()
    started = time.time()
    while time.time() - started < 600:
        seen = [n[0] for n in nodes()]
        if any(re.match(r"\d+ groups?", label) for label in seen) and not any("Looking" in label for label in seen):
            break
        time.sleep(5)
    else:
        print(sh("logcat -d | grep -iE 'picsift|tflite|WM-' | tail -60", check=False))
        raise RuntimeError(f"the scan did not finish: {seen}")
    print(f"scan finished {time.time() - started:.0f} s after opening the app:", seen)
    shot("insights")


def to_trash():
    tap(r"^Move \d+ to trash", 3)
    tap("(?i)^allow$", 5)
    find(r"cleared\.$")


def similar():
    home()
    tap("^Similar shots$", 4)
    shot("similar-groups")
    print("groups:", [n[0] for n in nodes()])
    # One group kept as it is, and taken back.
    tap("^Keep all$", 2)
    find(r"^(All \d+|Both) stay$")
    shot("similar-kept")
    tap("^Undo$", 2)
    if any(re.match(r"(All \d+|Both) stay$", n[0]) for n in nodes()):
        raise RuntimeError("the group should be open again")
    # One group by itself: a photo looked at large and kept, then the rest with one swipe.
    for _ in range(6):
        if any(n[0] == "5 shots" for n in nodes()):
            break
        sh("input swipe 540 1700 540 1000 500")
        time.sleep(1.5)
    tap("^5 shots$", 3)
    find("^Best of 5$")
    tap("^Shot 3 of 5$", 2)
    if any(n[0] == "Best of 5" for n in nodes()):
        raise RuntimeError("the third shot should be on screen by itself")
    shot("similar-picked")
    tap("^Shot 1 of 5$", 2)
    find("^Best of 5$")
    tap("^Shot 3 of 5$", 2)
    tap("^Keep$", 2)
    find("^Best of 4$")
    shot("similar-left")
    tap("^Keep$", 3)
    find("^2 kept, 3 to delete$")
    shot("similar-sorted")
    tap("^Undo$", 2)
    find("^5 shots$")
    # Opened again it starts from the beginning. Kept as a whole from the photo itself this time.
    tap("^5 shots$", 3)
    find("^Best of 5$")
    tap("^Keep all$", 3)
    find("^All 5 stay$")
    tap("^Undo$", 2)
    tap("^Sift all", 4)
    shot("similar")
    print("first group:", [n[0] for n in nodes()])
    held_drag("similar-swipe", 900, 1100)
    tap("^Choose yourself$", 2)
    shot("similar-choose")
    tap("^Back to the group$", 2)
    start = position()
    swipe("keep", 2)
    if position() == start:
        swipe("keep", 2)
    after = position()
    shot("similar-next")
    tap("^Undo$", 2)
    if after == start or position() != start:
        raise RuntimeError(f"undo should bring the whole group back: {start}, {after}, {position()}")
    for _ in range(12):
        if any(n[0] == "That was all of them." for n in nodes()):
            break
        swipe("keep", 2)
    shot("similar-done", 1.5)
    tap("^Review and delete$", 3)
    shot("similar-review")
    to_trash()
    shot("similar-cleared")


def piles():
    home()
    tap("^Quick piles$", 3)
    shot("piles")
    print("piles:", [n[0] for n in nodes()])
    for name in ("Exact copies", "Blurry and dark", "Memes", "Receipts and tickets"):
        tap(f"^{name}$", 3)
        shot("pile-" + name.split()[0].lower())
        tap("^Back$", 2)
    tap("^Receipts and tickets$", 3)
    x, y = find("^Photo$")
    sh(f"input tap {x} {y}")
    time.sleep(1)
    find("^Move 1 to trash")
    shot("pile-marked")
    sh(f"input tap {x} {y}")
    time.sleep(1)
    tap("^Mark all$", 2)
    to_trash()
    shot("pile-cleared")
    tap("^Back$", 2)
    tap("^From chats$", 3)
    tap("^Mark all$", 2)
    shot("pile-chats")
    to_trash()


def search():
    home()
    tap("^Search$", 3)
    shot("search-empty")
    sh("input text 'coffee'")
    time.sleep(6)
    shot("search")
    print("search:", [n[0] for n in nodes()])
    find(r"^\d+ match")
    tap("^Sweep th", 4)
    shot("search-sweep")
    find("^Search results$")


def taste():
    """Forty clear choices each way, then the app puts the likely ones first. The deletions come from piles."""
    home()
    open_month("June", 2025)
    x, y = find("^Keep$")
    for _ in range(8):
        for _ in range(12):
            sh(f"input tap {x} {y}")
            time.sleep(0.9)
        if any(re.search(r"sifted\.$", n[0]) for n in nodes()):
            break
    home()
    open_month("May", 2025)
    time.sleep(3)
    shot("likely-by-date")  # the usual order until someone asks for the other one
    tap("^Likely to go first$", 2)
    shot("likely-first")
    find("^You usually bin these$")
    # Five posters and five landscapes: every poster has to come before the first landscape.
    x, y = find("^Keep$")
    labelled = []
    for _ in range(10):
        labelled.append(any(n[0] == "You usually bin these" for n in nodes()))
        sh(f"input tap {x} {y}")
        time.sleep(1.5)
    print("labelled as usually binned, in order:", labelled)
    if labelled != [True] * 5 + [False] * 5:
        raise RuntimeError(f"the likely ones should come first: {labelled}")


def shrink():
    home()
    tap("^Big videos$", 4)
    x, y = find(r"^\d+ (MB|KB)$")
    sh(f"input swipe {x} {y} {x} {y} 900")
    time.sleep(3)
    shot("shrink-offer")
    tap("^Keep a smaller copy$", 2)
    shot("shrink")
    already = set(sh("ls /sdcard/Movies/PicSift", check=False).split())
    tap("^Make a smaller copy$", 1)
    shot("shrink-running", 0)
    for _ in range(80):
        made = [f for f in sh("ls /sdcard/Movies/PicSift", check=False).split() if f not in already]
        if made and made[0].endswith(".mp4") and not made[0].startswith("."):
            break
        time.sleep(3)
    else:
        print(sh("logcat -d | grep -iE 'picsift|transformer|WM-' | tail -60", check=False))
        raise RuntimeError("no smaller copy appeared")
    adb("pull", f"/sdcard/Movies/PicSift/{made[0]}", "/tmp/small.mp4")
    probe = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "format=duration,size:stream=codec_name,width,height",
                            "-of", "csv=p=0", "/tmp/small.mp4"], capture_output=True, text=True).stdout
    print("SHRUNK", made, probe)
    if min(int(n) for n in re.findall(r"\d+", probe.splitlines()[0].split(",", 1)[1])) != 720:
        raise RuntimeError(f"the copy should still be 720p: {probe}")
    home()
    tap("^Big videos$", 4)
    shot("shrink-done")
    print("videos after shrinking:", [n[0] for n in nodes()])


for title, fn in [("setup", setup), ("onboarding", onboarding), ("sweep", sweep), ("scan", scan),
                  ("trim", trim), ("collage", collage), ("buttons", buttons), ("privacy", privacy),
                  ("videos", videos), ("daily", daily), ("more", more), ("refused", refused), ("odd", odd), ("sdcard", sdcard), ("piles", piles), ("search", search),
                  ("similar", similar), ("shrink", shrink), ("taste", taste), ("photo dates untouched", untouched)]:
    if not sys.argv[4:] or title in ("setup", "onboarding", "scan", "photo dates untouched", *sys.argv[4:]):
        step(title, fn)

(OUT / "report.txt").write_text("\n".join(failures) or "all steps passed")
print("REPORT:", (OUT / "report.txt").read_text())
sh(f"logcat -d -b crash | tail -40", check=False)
(OUT / "crash.txt").write_text(sh("logcat -d -b crash | tail -60", check=False))
