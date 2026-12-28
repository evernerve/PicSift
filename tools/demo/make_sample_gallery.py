#!/usr/bin/env python3
"""Builds a small, fake photo gallery for demos. No personal pictures are involved.

The landscapes are drawn by this script. The few real photographs come from the sample data shipped
with scikit-image (public domain / CC0) and scikit-learn (CC BY 2.0, see docs/CREDITS.md).

    pip install pillow numpy scikit-image scikit-learn   # plus ffmpeg on PATH
    python3 tools/demo/make_sample_gallery.py out/gallery
"""
import os
import random
import subprocess
import sys
from datetime import datetime
from pathlib import Path

import numpy as np
import skimage
import sklearn
from PIL import Image, ImageDraw, ImageFilter

W, H = 1200, 1600


def gradient(stops, w=W, h=H):
    y = np.linspace(0, 1, h)
    pos = [p for p, _ in stops]
    cols = [np.interp(y, pos, [c[i] for _, c in stops]) for i in range(3)]
    col = np.stack(cols, axis=1).astype(np.uint8)
    return Image.fromarray(np.repeat(col[:, None, :], w, axis=1))


def glow(img, x, y, r, colour):
    layer = Image.new("RGB", img.size, (0, 0, 0))
    ImageDraw.Draw(layer).ellipse((x - r * 2, y - r * 2, x + r * 2, y + r * 2), fill=tuple(c // 2 for c in colour))
    layer = layer.filter(ImageFilter.GaussianBlur(r))
    img = Image.fromarray(np.minimum(np.asarray(img, np.uint16) + np.asarray(layer), 255).astype(np.uint8))
    ImageDraw.Draw(img).ellipse((x - r, y - r, x + r, y + r), fill=colour)
    return img


def ridge(rng, base, amp, step):
    """A jagged skyline from midpoint noise."""
    xs = list(range(0, W + step, step))
    ys, v = [], base
    for _ in xs:
        v += rng.uniform(-amp, amp)
        v += (base - v) * 0.25
        ys.append(v)
    return list(zip(xs, ys)) + [(W + step, H), (0, H)]


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


SKIES = {
    "sunset": [(0, (44, 38, 92)), (0.4, (190, 86, 110)), (0.62, (252, 170, 100)), (1, (255, 214, 150))],
    "dawn": [(0, (92, 122, 176)), (0.45, (178, 176, 204)), (0.65, (250, 206, 184)), (1, (255, 232, 214))],
    "day": [(0, (44, 108, 190)), (0.6, (150, 198, 236)), (1, (222, 238, 248))],
    "night": [(0, (6, 10, 30)), (0.6, (22, 36, 78)), (1, (50, 62, 110))],
}


def stars(img, rng, n=450):
    d = ImageDraw.Draw(img)
    for _ in range(n):
        x, y, r = rng.uniform(0, W), rng.uniform(0, H * 0.6), rng.choice([1, 1, 1, 2, 3])
        v = rng.randint(150, 255)
        d.ellipse((x, y, x + r, y + r), fill=(v, v, v))


def mountains(rng, sky):
    img = gradient(SKIES[sky])
    if sky == "night":
        stars(img, rng)
    img = glow(img, rng.randint(250, 950), rng.randint(420, 760), 80 if sky != "night" else 55,
               (255, 236, 190) if sky != "night" else (230, 236, 255))
    haze = SKIES[sky][-1][1]
    deep = (20, 26, 52) if sky in ("night", "sunset") else (28, 62, 70)
    d = ImageDraw.Draw(img)
    for i in range(5):
        d.polygon(ridge(rng, H * (0.56 + i * 0.09), 90 - i * 12, 34), fill=mix(haze, deep, 0.25 + i * 0.185))
    return img


def sea(rng, sky):
    img = gradient(SKIES[sky])
    sx = rng.randint(350, 850)
    horizon = int(H * 0.6)
    img = glow(img, sx, horizon - 130, 90, (255, 224, 170))
    top, bottom = SKIES[sky][-2][1], (10, 34, 62)
    img.paste(gradient([(0, mix(top, bottom, 0.35)), (1, bottom)], W, H - horizon), (0, horizon))
    d = ImageDraw.Draw(img)
    for _ in range(900):
        y = horizon + rng.random() ** 1.6 * (H - horizon)
        spread = 40 + (y - horizon) * 0.45
        x = rng.gauss(sx, spread)
        length = rng.uniform(8, 30 + (y - horizon) * 0.08)
        d.line((x - length, y, x + length, y), fill=mix((255, 214, 160), bottom, rng.random() * 0.6), width=3)
    return img


def forest(rng, sky):
    img = gradient(SKIES[sky])
    img = glow(img, rng.randint(300, 900), 520, 70, (255, 244, 214))
    d = ImageDraw.Draw(img)
    haze = SKIES[sky][-1][1]
    for layer in range(4):
        colour = mix(haze, (8, 36, 32), 0.3 + layer * 0.22)
        base = H * (0.66 + layer * 0.1)
        x = -40
        while x < W + 40:
            height = rng.uniform(150, 300) * (0.7 + layer * 0.2)
            width = height * 0.42
            for k in range(4):
                top = base - height + k * height * 0.2
                half = width * (0.35 + k * 0.22) / 1.4
                d.polygon([(x, top), (x - half, top + height * 0.38), (x + half, top + height * 0.38)], fill=colour)
            x += width * rng.uniform(0.45, 0.75)
        d.rectangle((0, base - 20, W, H), fill=colour)
    return img


def dunes(rng, sky):
    img = gradient(SKIES[sky])
    img = glow(img, rng.randint(300, 900), 560, 100, (255, 240, 200))
    d = ImageDraw.Draw(img)
    for i in range(4):
        base, phase = H * (0.6 + i * 0.1), rng.uniform(0, 6)
        pts = [(x, base + 70 * np.sin(x / (170 + i * 40) + phase)) for x in range(0, W + 20, 20)]
        d.polygon(pts + [(W, H), (0, H)], fill=mix((236, 172, 106), (112, 58, 40), i * 0.3))
    return img


def city(rng, sky):
    img = gradient(SKIES[sky])
    stars(img, rng, 160)
    d = ImageDraw.Draw(img)
    for layer, colour in enumerate([(30, 34, 70), (14, 16, 38)]):
        x = 0
        while x < W:
            bw, bh = rng.randint(80, 180), rng.randint(300, 800) - layer * 140
            top = H - 260 - bh + layer * 160
            d.rectangle((x, top, x + bw - 6, H), fill=colour)
            for wy in range(top + 24, H - 280, 44):
                for wx in range(x + 16, x + bw - 30, 34):
                    if rng.random() < 0.28:
                        d.rectangle((wx, wy, wx + 14, wy + 20), fill=rng.choice([(255, 206, 120), (170, 210, 255)]))
            x += bw
    return img


def aurora(rng, sky):
    img = gradient(SKIES["night"])
    stars(img, rng)
    for colour in [(40, 220, 150), (60, 170, 220), (130, 90, 210)]:
        layer = Image.new("RGB", (W, H), 0)
        d = ImageDraw.Draw(layer)
        base, phase = rng.uniform(380, 700), rng.uniform(0, 6)
        for x in range(0, W, 8):
            y = base + 160 * np.sin(x / 210 + phase)
            d.line((x, y - rng.uniform(120, 330), x, y), fill=mix((0, 0, 0), colour, rng.uniform(0.35, 0.8)), width=10)
        layer = layer.filter(ImageFilter.GaussianBlur(14))
        img = Image.fromarray(np.minimum(np.asarray(img, np.uint16) + np.asarray(layer), 255).astype(np.uint8))
    d = ImageDraw.Draw(img)
    d.polygon(ridge(rng, H * 0.82, 60, 40), fill=(5, 9, 20))
    return img


SCENES = [(mountains, "sunset"), (sea, "sunset"), (forest, "dawn"), (dunes, "day"), (city, "night"),
          (aurora, "night"), (mountains, "dawn"), (sea, "dawn"), (mountains, "night"), (forest, "day"),
          (dunes, "sunset"), (mountains, "day")]


def real_photos():
    sk = Path(skimage.__file__).parent / "data"
    sl = Path(sklearn.__file__).parent / "datasets" / "images"
    return [sk / "coffee.png", sk / "chelsea.png", sl / "china.jpg", sl / "flower.jpg", sk / "rocket.jpg"]


def save(img, path, taken, sideways=False):
    exif = Image.Exif()
    stamp = taken.strftime("%Y:%m:%d %H:%M:%S")
    exif[306] = stamp
    exif.get_ifd(0x8769)[36867] = stamp
    # Phone-sized with a little sensor grain, so file sizes in the app look like a real gallery's.
    img = img.convert("RGB")
    scale = 3200 / max(img.size)
    img = img.resize((round(img.width * scale), round(img.height * scale)), Image.LANCZOS)
    grain = np.random.default_rng(1).normal(0, 3, (img.height, img.width, 1)).astype(np.int16)
    img = Image.fromarray(np.clip(np.asarray(img, np.int16) + grain, 0, 255).astype(np.uint8))
    if sideways:  # how most phones store an upright photo: lying down, with a note to turn it
        img = img.transpose(Image.ROTATE_90)
        exif[274] = 6
    img.save(path, quality=92, exif=exif)
    os.utime(path, (taken.timestamp(), taken.timestamp()))


def video(still, path, taken, seconds):
    """A slow push-in on a still, so there is something for the player and trimmer to show."""
    frames = seconds * 30
    subprocess.run([
        "ffmpeg", "-loglevel", "error", "-y", "-loop", "1", "-i", str(still),
        "-vf", f"scale=1440:1920,zoompan=z='1+0.35*on/{frames}':d=1:x='iw/2-iw/zoom/2':"
               f"y='ih/2-ih/zoom/2':s=720x960:fps=30",
        "-frames:v", str(frames), "-c:v", "libx264", "-b:v", "8M", "-minrate", "8M", "-bufsize", "8M",
        "-x264-params", "nal-hrd=cbr", "-pix_fmt", "yuv420p",
        "-metadata", f"creation_time={taken:%Y-%m-%dT%H:%M:%SZ}", str(path),
    ], check=True)
    os.utime(path, (taken.timestamp(), taken.timestamp()))


def main(out):
    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    rng = random.Random(7)
    photos = real_photos()
    # month -> (number of pictures, number of videos). The newest month comes first in the app.
    months = {(2026, 11): (9, 1), (2026, 10): (7, 0), (2026, 9): (6, 1), (2026, 8): (8, 0),
              (2026, 7): (5, 1), (2026, 6): (6, 0)}
    scene = 0
    for (year, month), (pictures, videos) in months.items():
        for i in range(pictures):
            taken = datetime(year, month, 2 + i * 3, 9 + i % 9, 15)
            path = out / f"IMG_{taken:%Y%m%d_%H%M%S}.jpg"
            if photos and i % 3 == 1:
                save(Image.open(photos.pop(0)), path, taken)
                continue
            draw, sky = SCENES[scene % len(SCENES)]
            scene += 1
            save(draw(rng, sky), path, taken, sideways=month == 10)
        for v in range(videos):
            # Early in the month, so that the video is the second card of its sweep.
            taken = datetime(year, month, 3, 8 + v, 40)
            still = out / "still.png"
            draw, sky = SCENES[(scene + 1) % len(SCENES)]
            draw(rng, sky).save(still)
            video(still, out / f"VID_{taken:%Y%m%d_%H%M%S}.mp4", taken, 12)
            still.unlink()
    print(f"{len(list(out.iterdir()))} files in {out}")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "out/gallery")
