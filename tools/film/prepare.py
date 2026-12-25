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
for f in [*captures.glob("*.webp"), captures / "collage-output.jpg"]:
    shutil.copy(f, media)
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
circle = lambda x, y, r: f"M{x - r} {y}a{r} {r} 0 1 0 {2 * r} 0a{r} {r} 0 1 0 {-2 * r} 0Z"
orbs = "".join(circle(*c) for c in [(240, 2033, 85), (403, 2038, 50), (540, 2033, 59), (677, 2033, 59), (840, 2033, 85)])
data = {"PHOTOS": photos, "MONTHS": names, "SHOTS": shots, "ORBS": orbs,
        "TRIM": {"y": 1630, "h": 147, "w": 42, "from": 996, "to": 576}}
(HERE / "data.js").write_text("".join(f"const {k} = {json.dumps(v)};\n" for k, v in data.items()))
