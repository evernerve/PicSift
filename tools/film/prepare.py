#!/usr/bin/env python3
"""Collects what film.html needs into media/ and data.js.

    python3 tools/film/prepare.py <captures-dir> <sample-gallery-dir>
"""
import json
import re
import shutil
import sys
from pathlib import Path

from PIL import Image

HERE = Path(__file__).parent
captures, gallery = Path(sys.argv[1]), Path(sys.argv[2])
media = HERE / "media"
(media / "thumb").mkdir(parents=True, exist_ok=True)
for f in captures.glob("*.webp"):
    # The emulator puts its clock right in the corner, where a rounded screen cuts it in half. The
    # light behind it is smooth, so blending from the row above to the row below hides the gap.
    im = Image.open(f).convert("RGB")
    ends = Image.new("RGB", (150, 2))
    ends.paste(im.crop((0, 38, 150, 39)), (0, 0))
    ends.paste(im.crop((0, 131, 150, 132)), (0, 1))
    im.paste(ends.resize((150, 184), Image.BILINEAR).crop((0, 46, 150, 138)), (0, 39))
    im.save(media / f.name, quality=95)
shutil.copy(captures / "collage-output.jpg", media)
shutil.copy(HERE / "../../branding/picsift_icon_512.png", media / "icon.png")

names = ["June", "July", "August", "September", "October", "November"]
photos = []
for f in sorted(gallery.glob("IMG_*.jpg")):
    im = Image.open(f)
    side = min(im.width, im.height * 3 // 4)
    box = ((im.width - side) // 2, (im.height - side * 4 // 3) // 2)
    im.crop((*box, box[0] + side, box[1] + side * 4 // 3)).resize((408, 544), Image.LANCZOS).save(media / "thumb" / f.name, quality=90)
    photos.append({"f": f.name, "m": int(re.match(r"IMG_\d{4}(\d\d)", f.name)[1]) - 6})

# Later entries are drawn over earlier ones.
shots = ["months"] + [f"card-{i:02}" for i in range(1, 9)] + [
    "complete", "review", "system-confirm", "trashed", "trim-open", "trim", "trim-speed", "trim-queued"]
# Where things are on a 1080 x 2400 capture. A photo is 996 wide, as tall as its shape needs, and centred.
MIDDLE = 1079
november = [f for f in gallery.iterdir() if "_202611" in f.name]
first_cards = sorted(november, key=lambda f: f.name.split("_", 1)[1])[:8]
cards = []
for f in first_cards:
    w, h = Image.open(f).size if f.suffix == ".jpg" else (3, 4)
    height = round(996 * h / w)
    cards.append([42, MIDDLE - height // 2, 996, height])
data = {"PHOTOS": photos, "MONTHS": names, "SHOTS": shots, "CARDS": cards,
        "BUTTONS": {"keep": [871, 2000], "delete": [209, 2000]},
        "TRIM": {"y": 1487, "h": 167, "w": 48, "from": 980, "to": 634}}
(HERE / "data.js").write_text("".join(f"const {k} = {json.dumps(v)};\n" for k, v in data.items()))
