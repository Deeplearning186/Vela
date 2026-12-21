"""Render the moving leaves and seeds for Meadow.

Run python tools/artwork/meadow.py with Python 3.9+, Pillow, NumPy and FFmpeg
with libx264. Pass an output PNG as the only argument to preview the first frame.
The painting is a fixed backdrop. Only the objects in the breeze move.
"""

from math import ceil, cos, sin, tau
from pathlib import Path
import random
import subprocess
import sys

import numpy as np
from PIL import Image, ImageColor, ImageDraw, ImageFilter, ImageOps

W, H, FPS, FRAMES = 1080, 1920, 24, 192
SOURCE = Path(__file__).with_name("meadow-source.png")
RES = SOURCE.parents[2] / "app/src/main/res"
AA = 3


def shade(a, b, amount):
    t = min(1, max(0, amount))
    return tuple(round(x + (y - x) * t) for x, y in zip(a, b))


GREENS = [
    tuple(map(ImageColor.getrgb, pair)) for pair in [
        ("#225832", "#badd50"), ("#54792d", "#f0ed73"), ("#204d33", "#78ae38"),
        ("#718731", "#f8dc5d"), ("#31713f", "#c2e953"),
    ]
]


def layer(canvas, x, y, radius, shadow=0):
    """Supersample a small region with subpixel motion and a soft penumbra."""
    left, top = round(x) - radius, round(y) - radius
    edge = radius * 2
    tile = Image.new("RGBA", (edge * AA, edge * AA))

    def point(u, v):
        return round((x - left + u) * AA), round((y - top + v) * AA)

    def paste():
        patch = tile.resize((edge, edge), Image.Resampling.LANCZOS)
        if shadow:
            mask = patch.getchannel("A").filter(ImageFilter.GaussianBlur(shadow))
            mask = mask.point(lambda value: round(value * 0.15))
            box = (left - shadow, top + shadow * 2)
            canvas.paste((32, 61, 36), (*box, box[0] + edge, box[1] + edge), mask)
        canvas.paste(patch, (left, top), patch)

    return ImageDraw.Draw(tile), point, paste


def leaf(canvas, x, y, length, hue, angle, roll):
    """Two curved blades, joined at the midrib and rolled into the wind."""
    pen, point, paste = layer(canvas, x, y, ceil(length * 0.92), round(length * 0.08))
    dark, light = GREENS[hue]
    ux, uy = cos(angle), sin(angle)

    def project(s, side=0):
        # A curled tip and twist towards the stem prevent a flat edge-on pose.
        a = roll + 0.58 * (s - 0.5)
        u = s - 0.5
        v = 0.078 * (1 - 4 * u * u) * sin(roll)
        v += sin(s * tau / 2) * (0.193 * side * cos(a) - 0.086 * abs(side) * sin(a))
        return point(length * (ux * u - uy * v), length * (uy * u + ux * v))

    stem = shade(dark, light, 0.27)
    pen.line([project(-0.14), project(0.18)], fill=stem, width=max(2, round(length * 0.061)))
    for side in (-1, 1):
        edge = [project(i / 14, side) for i in range(15)]
        rib = [project(i / 14) for i in range(15)]
        lum = 0.54 + 0.31 * side * cos(roll + 0.5) + 0.23 * sin(roll)
        blade = shade(dark, light, lum)
        pen.polygon(edge + rib[::-1], fill=blade)
        pen.line(edge, fill=shade(blade, dark, 0.45), width=1)
        if length > 26:
            for i in (0.15, 0.33, 0.51):
                pen.line([project(i), project(i + 0.19, 0.77 * side)], fill=shade(blade, light, 0.4), width=1)
    pen.line(rib, fill=shade(dark, light, 0.79), width=max(1, round(length * 0.052)))
    paste()


def seed(canvas, x, y, size, angle):
    """Backlit down with a short hanging stem, tilting as it catches the wind."""
    pen, point, paste = layer(canvas, x, y, ceil(size * 1.3))

    def rotate(u, v):
        return point(size * (u * cos(angle) - v * sin(angle)), size * (v * cos(angle) + u * sin(angle)))

    for i in range(-5, 6):
        a = i * 0.239
        r = 0.49 + 0.03 * cos(i * 2)
        pen.line([rotate(0, 0), rotate(r * 0.6 * sin(a), -r * 0.48 * cos(a)), rotate(r * sin(a), -r * cos(a))],
                 fill=(255, 255, 231, 220), width=2)
    pen.line([rotate(0, 0), rotate(-0.07, 0.36), rotate(-0.06, 0.55)], fill="#fff9cc", width=2)
    pen.line([rotate(-0.06, 0.55), rotate(-0.03, 0.74)], fill="#f8c768", width=4)
    paste()


def drift(canvas, t, phase, height, size, hue):
    # Each leaf traverses the view once and returns while beyond the edges.
    p = (t + phase) % 1
    down = hue is not None
    near = size / 72
    a = tau * (2 * p + height / H)
    gust = tau * (t - height / (2 * H))
    x = W * 0.5 + (p - 0.5) * (W + 275 + 240 * near)
    x += 78 * sin(gust) + 34 * cos(a)
    y = height + (p - 0.5) * (260 + 213 * near if down else -178)
    y += 71 * cos(a + 1) + 24 * sin(gust * 3 + phase) + 31 * sin(a * 1.5)
    if x < -size or x > W + size:
        return
    if down:
        angle = 0.33 - 0.7 * sin(a + 1) + 0.79 * cos(1.5 * a) + 0.19 * sin(gust)
        roll = a * 1.5 + 0.81 * cos(a * 0.5 + phase)
        leaf(canvas, x, y, size * (1 + 0.08 * sin(gust)), hue, angle, roll)
    else:
        seed(canvas, x, y, size, 0.31 + 0.33 * cos(a + phase) + 0.18 * sin(gust * 2))


def motes(canvas, t, particles):
    """A sparse set of pollen grains floating through shafts of light."""
    for left, top, radius, phase in particles:
        p = (t + phase) % 1
        a = tau * (p + phase)
        x = left + (p - 0.5) * 296 + 28 * sin(a)
        y = top - 112 * p + 27 * cos(a * 2)
        r = ceil(4 * radius)
        power = sin(p * tau / 2)**2 * (0.7 + 0.3 * sin(a * 3))
        if power < 0.04:
            continue
        dx = np.arange(-r, r + 1, dtype=np.float32)
        d2 = ((dx + round(x) - x)**2 + (dx[:, None] + round(y) - y)**2) / radius**2
        alpha = np.minimum(1, power * (np.exp(-d2) + 0.29 * np.exp(-d2 / 8)))
        mask = Image.fromarray(np.uint8(255 * alpha))
        corner = (round(x) - r, round(y) - r)
        canvas.paste((255, 255, 201), (*corner, corner[0] + mask.width, corner[1] + mask.height), mask)


def chimney(canvas, t):
    # Each parcel emerges at the side vent. It spreads and cools as the wind
    # carries it towards the cloud bank. Blend densities before compositing.
    density = np.zeros((348, 316), dtype=np.float32)
    for i in range(78):
        p = (2 * t + i / 78) % 1
        eddy = tau * (t * 3 - 1.3 * p)
        gust = tau * (t - p * 0.53)
        x = 380 + 142 * p + 27 * p * sin(gust) + 12 * p * sin(eddy)
        y = 653 - 202 * p - 11 * p * cos(eddy) - 20 * p * cos(gust)
        x += 4 * sin((i % 3) * tau / 3) * p
        radius = (4 + 21 * p) * (1 + 0.24 * cos(eddy))
        amplitude = 0.36 * min(1, 24 * p) * (1 - p)**1.6
        side = ceil(2.6 * radius)
        dx = np.arange(-side, side + 1, dtype=np.float32)
        d2 = ((dx + round(x) - x)**2 + (dx[:, None] + round(y) - y)**2) / radius**2
        left, top = round(x) - side - 350, round(y) - side - 320
        density[top:top + len(dx), left:left + len(dx)] += amplitude * np.exp(-d2)
    mask = Image.fromarray(np.uint8(255 * (1 - np.exp(-density))))
    canvas.paste((255, 250, 234), (350, 320, 666, 668), mask)


def swallow(canvas, t, origin, height, size):
    a = tau * (t + origin * 0.00016)
    x = origin + 151 * sin(a)
    y = height + 46 * cos(a) - 25 * sin(2 * a)
    span = size * (0.84 + 0.16 * cos(a))
    pen, point, paste = layer(canvas, x, y, ceil(size * 1.3))
    bank = 0.5 * sin(a)
    wing = sin(12 * a) * (0.14 + 0.12 * sin(3 * a))
    for side in (-1, 1):
        pen.polygon([point(u * span * side, span * (v + u * (wing + bank * side))) for u, v in [
            (0, 0), (0.35, -0.21), (1, -0.31), (0.41, -0.073), (0, 0.19),
        ]], fill="#294d54")
    paste()


def frame(t):
    scene = backdrop.copy()
    chimney(scene, t)
    for spec in [(682, 513, 12), (742, 534, 17), (794, 487, 11)]:
        swallow(scene, t, *spec)
    for spec in breeze:
        drift(scene, t, *spec)
    motes(scene, t, particles)
    return scene


if __name__ == "__main__":
    rng = random.Random(75)
    backdrop = ImageOps.fit(Image.open(SOURCE).convert("RGB"), (W, H), method=Image.Resampling.LANCZOS)
    # Start phase, height at mid-flight, apparent length in pixels and palette.
    breeze = [
        (0.42, 255, 24, 2), (0.21, 485, 51, 4), (0.32, 509, 35, 1),
        (0.62, 346, 44, 0), (0.53, 417, 26, 1), (0.97, 319, 29, 2),
        (0.78, 627, 29, 0), (0.61, 733, 24, 2), (0.83, 794, 52, 1),
        (0.01, 960, 33, 0), (0.16, 1077, 45, 3), (0.94, 1144, 36, 1),
        (0.36, 1271, 65, 4), (0.68, 1336, 24, 3), (0.52, 1409, 37, 0),
        (0.89, 1544, 57, 1), (0.72, 1682, 55, 0), (0.07, 1717, 52, 1),
    ]
    breeze += [(rng.random(), rng.uniform(725, 1780), rng.uniform(17, 37), None) for _ in range(11)]
    breeze.sort(key=lambda spec: spec[2])
    particles = [(rng.uniform(-75, W + 75), rng.uniform(510, H), rng.uniform(1.4, 4), rng.random())
                 for _ in range(144)]
    first = frame(0)
    if len(sys.argv) > 1:
        first.save(sys.argv[1])
        raise SystemExit
    assert first.tobytes() == frame(1).tobytes()
    first.save(RES / "drawable-nodpi/meadow.webp", quality=94, method=6)
    with subprocess.Popen([
        "ffmpeg", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24",
        "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-", "-an", "-c:v", "libx264", "-crf", "18",
        "-threads", "3", "-preset", "medium", "-profile:v", "high", "-level:v", "4.0",
        "-pix_fmt", "yuv420p", "-vf", "scale=out_color_matrix=bt709", "-colorspace", "bt709",
        "-color_primaries", "bt709", "-color_trc", "bt709", "-movflags", "+faststart",
        "-g", "96", str(RES / "raw/meadow.mp4"),
    ], stdin=subprocess.PIPE) as encoder:
        for i in range(FRAMES):
            encoder.stdin.write((first if i == 0 else frame(i / FRAMES)).tobytes())
            if i % FPS == 0:
                print(f"Rendered {i // FPS} seconds", flush=True)
    if encoder.returncode:
        raise SystemExit(encoder.returncode)
