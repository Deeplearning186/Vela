"""Render Solstice with Python 3.9+, NumPy, SciPy, Pillow and FFmpeg with libx264.

Run python tools/artwork/solstice.py to regenerate the loop and its first frame.
Supply an output PNG as the only argument for a still preview.
"""

import math
from pathlib import Path
import subprocess
import sys

import numpy as np
from PIL import Image, ImageDraw
from scipy.interpolate import PchipInterpolator
from scipy.ndimage import gaussian_filter, map_coordinates

W, H, HORIZON = 1080, 1920, 1075
SX, SY, RADIUS = 578, 733, 149
FPS, FRAMES = 24, 192
TAU = math.tau
RES = Path(__file__).resolve().parents[2] / "app/src/main/res"
rng = np.random.default_rng(3247)
X = np.arange(W, dtype=np.float32)


def rgb(color):
    return np.array(list(bytes.fromhex(color)), dtype=np.float32)


def mix(a, b, t):
    return a + (b - a) * np.clip(t, 0, 1)[..., None]


def palette(x, stops):
    pos, colors = zip(*stops)
    return np.stack([np.interp(x, pos, c) for c in zip(*map(rgb, colors))], axis=-1).astype(np.float32)


def curve(x, knots):
    """A monotone spline for dune contours, preserving sharp tips."""
    u, v = zip(*knots)
    return PchipInterpolator(u, v)(np.clip(x, u[0], u[-1])).astype(np.float32)


def turbulence(x, y, scale, stretch=1, octaves=5):
    result = np.zeros(np.broadcast_shapes(x.shape, y.shape), dtype=np.float32)
    for octave in range(octaves):
        u, v = np.broadcast_arrays((x - x.min()) / (scale * stretch), (y - y.min()) / scale)
        cells = rng.standard_normal((int(v.max()) + 5, int(u.max()) + 5), dtype=np.float32)
        result += map_coordinates(cells, [v + 2, u + 2], order=3) * 0.56**octave
        scale *= 0.49
    return result


def atmosphere():
    y = np.arange(HORIZON, dtype=np.float32)[:, None]
    # High desert dusk. The smallest scattering radii stay very bright above the sun.
    sky = palette(y, [
        (0, "27134a"), (199, "793156"), (403, "dd5359"), (635, "ff814b"),
        (799, "ffac52"), (960, "ffd07c"), (1010, "ffb254"),
    ])
    dist = np.hypot(X - SX, y - SY)
    glow = np.maximum(dist - RADIUS, 0)
    sky = sky + rgb("583618") * np.exp(-glow / 260)[..., None]
    sky += rgb("62220b") * np.exp(-glow / 57)[..., None]
    sky += rgb("6b6346") * np.exp(-glow / 7)[..., None]
    sky += rgb("020304") * turbulence(X, y, 94, 2)[..., None]
    sun = palette(y, [(SY - RADIUS, "fffffa"), (SY, "ffffdd"), (SY + RADIUS, "ffef93")])
    sky = mix(sky, sun, RADIUS + 0.5 - dist)
    sky = mix(sky, rgb("ffefa3"), 0.1 * np.exp(-np.abs(dist - RADIUS * 1.34) / 1.25))

    # Banks of cirrus pick up light along their ragged lower edges.
    for center, width, size, tilt, stretch in [(260, 181, 70, -0.18, 3.4), (505, 123, 47, 0.04, 5.8),
                                              (706, 94, 24, -0.06, 6.5), (880, 75, 11, 0.02, 8)]:
        warp = turbulence(X, y, size * 1.7, 3, 4)
        cy = y - tilt * (X - SX) + 0.034 * (X - SX)**2 / 100 + warp * size * 0.23
        vapour = turbulence(X, cy, size, stretch, 6)
        vapour -= 0.42 + ((cy - center) / width)**2
        vapour -= 1.45 * np.exp(-((X - SX) / 234)**2)
        edge = -np.gradient(gaussian_filter(vapour, 2), axis=0) * size * 0.46
        rim = np.clip(edge + 0.2 - 0.33 * vapour, 0, 1)
        high = palette(y, [(0, "8d3b6b"), (263, "e56e75"), (480, "ffae7c"), (780, "ffe781")])
        low = palette(y, [(0, "42184d"), (248, "942c55"), (485, "e84743"), (793, "ff7e32")])
        bank = mix(low, high, rim)
        alpha = np.clip(vapour * 2 + 0.55, 0, 1) * np.clip((dist - RADIUS) / 145, 0, 1)
        sky = mix(sky, bank, alpha * 0.71)

    # Dry distant mountain silhouettes fading into bright dust beneath the sun.
    for i, color in enumerate(["ffae56", "f68947", "df6039"]):
        relief = turbulence(X, X * 0, 70, 1, 7)
        profile = 947 + i * 25 - 76 * ((X - SX) / 545)**2 + relief * 9
        rock = mix(rgb(color), rgb("ffcc6d"), np.exp(-((X - SX) / 248)**2))
        rock = mix(rock, rgb("ffbf60"), (y - profile) / 108)
        sky = mix(sky, rock, y - profile + 0.5)
    return sky


def dune(canvas, knots, crest, lit_from, depth, colors):
    """Build a sunlit face and a steep slip face on either side of a winding crest."""
    top = min(y for _, y in knots)
    end = min(H, top + depth * 2)
    y = np.arange(top - 4, end, dtype=np.float32)[:, None]
    edge = curve(X, knots)
    edge += turbulence(X, X * 0, 35) * 0.48
    fold = curve(y, crest)
    dist = y - edge
    side = (X - fold) * lit_from
    under = np.maximum(dist / depth, 0)
    span = np.abs(side / depth)
    ridge = np.exp(-span * 4.2) * np.exp(-under * 1.2)
    outline = np.exp(-np.abs(dist) / 7.0)
    upper, lower, dark, bounce = map(rgb, colors)
    sun = mix(upper, lower, under**0.74 + 0.15 * np.sin(4 * span - 3 * under))
    sun += rgb("392320") * (ridge + 0.3 * outline)[..., None]
    lee = mix(dark, bounce, 0.22 * np.exp(-span * 0.9) + 0.86 * under**1.1)
    lee += rgb("531e0e") * (outline * 0.43 + ridge * 0.72)[..., None]
    lee += rgb("2a0707") * np.exp(-((1.4 * under + 0.9 * span - 0.68) / 0.32)**2)[..., None]

    # Low-angle light catches wind ripples, foreshortened up towards the horizon.
    rough = turbulence(X, y, 76, 1.5, 4)
    phase = y + rough * 4 + side * 0.23 + 0.0004 * (X - 600)**2
    phi = phase * TAU / (depth * 0.035)
    ripples = np.cos(phi) - 0.32 * np.sin(2 * phi)
    strength = np.clip((under - 0.03) * 6, 0, 1) * np.clip(0.66 + 0.22 * rough, 0, 1)
    sand = ripples * strength + rough * 0.28
    sun += rgb("100c08") * sand[..., None]
    lee += rgb("030102") * sand[..., None]
    face = mix(lee, sun, (side + 0.85) / 1.7)
    face += rgb("5d4315") * np.exp(-np.abs(side) / 1.1 - 2 * under)[..., None]
    surface = canvas[top - 4:end]
    surface[:] = mix(surface, face, dist + 0.5)
    return edge


def landscape():
    view = np.zeros((H, W, 3), dtype=np.float32)
    view[:HORIZON] = atmosphere()
    dune(view, [(0, 1028), (237, 934), (396, 973), (649, 1020), (1080, 1065)],
         [(934, 237), (973, 278), (1004, 372), (1093, 304)], 1, 149,
         ["ffba54", "f05c20", "a12a3b", "f27836"])
    dune(view, [(0, 1098), (246, 1022), (493, 998), (917, 880), (1080, 952)],
         [(880, 917), (929, 877), (1031, 721), (1086, 697), (1188, 819)], -1, 211,
         ["ffae43", "d8401c", "681238", "d13d28"])
    dune(view, [(0, 1025), (61, 1004), (185, 1042), (533, 1116), (837, 1173), (1080, 1107)],
         [(1004, 61), (1063, 156), (1152, 230), (1358, 60)], 1, 208,
         ["ff9a2d", "d83a1b", "541139", "a81a24"])
    main = dune(view, [(0, 1275), (186, 1205), (447, 1172), (739, 1055), (898, 1112), (1080, 1172)],
                [(1055, 739), (1129, 672), (1258, 435), (1354, 387), (1488, 637), (1676, 697)], -1, 392,
                ["ff971d", "b7211c", "35042e", "b92028"])
    near = dune(view, [(0, 1359), (59, 1337), (273, 1380), (700, 1520), (858, 1482), (1080, 1315)],
                [(1337, 59), (1412, 137), (1525, 115), (1713, 621)], 1, 357,
                ["fb701c", "8f1024", "31022b", "7a0e30"])
    dune(view, [(0, 1680), (382, 1620), (657, 1521), (941, 1388), (1080, 1420)],
         [(1388, 941), (1490, 882), (1697, 451), (1810, 419), (1920, 529)], -1, 488,
         ["ec541c", "6c082e", "1e0827", "51072e"])
    y = np.arange(H, dtype=np.float32)[:, None]
    view = mix(view, rgb("190827"), 0.76 * np.clip((y - 1460) / 460, 0, 1)**1.5)
    view += rgb("4a2306") * np.exp(-((X - SX) / 192)**2 - ((y - 950) / 167)**2)[..., None]
    view += rng.standard_normal((H, W, 1), dtype=np.float32) * 1.55
    return np.clip(view, 0, 255).astype(np.uint8), (main, near)


def wisp(top, height, drift, tint, envelope):
    """Advect two overlapping fields so the wind always blows in one direction."""
    y = np.arange(height, dtype=np.float32)[:, None]
    x = np.arange(W + drift * 2 + 1, dtype=np.float32)
    warp = turbulence(x, y, 33, 4, 3)
    vapour = turbulence(x, y + warp * 6, 14, 8, 5)
    density = np.clip(0.3 + vapour * 0.28, 0, 1)
    source = backdrop[top:top + height]
    light = (rgb(tint) - source) * envelope(y + top)[..., None]

    def blow(canvas, t):
        def shift(offset):
            ix = math.floor(offset)
            return density[:, ix:ix + W] * (1 - offset + ix) + density[:, ix + 1:ix + W + 1] * (offset - ix)

        blend = t * t * (3 - 2 * t)
        a = shift(drift * (1 - t)) * (1 - blend) + shift(drift * (2 - t)) * blend
        canvas[top:top + height] += a[..., None] * light

    return blow


def wind():
    def mist(y):
        return 0.38 * np.exp(-((y - 828 - X * 0.007) / 32)**2)

    def plume(edge, tip):
        return lambda y: 0.47 * np.exp(-((edge - y - 7) / 26)**2 - ((X - tip) / 228)**2)

    return [
        wisp(750, 164, 121, "ff9c26", mist),
        wisp(956, 346, 342, "ffcb6b", plume(edges[0], 753)),
        wisp(1260, 321, 381, "ff9a2d", plume(edges[1], 218)),
    ]


def bird(canvas, t, offset, x, y, size):
    """Gliding, banking and beating wings at integer frequencies over one orbit."""
    a = TAU * (t + offset)
    x += math.sin(a) * 256
    y += math.cos(a) * 63 + math.sin(a * 2) * 28
    wing = math.sin(a * 11) * (0.12 + 0.09 * math.cos(a * 3))
    bank = 0.45 * math.sin(a) + 0.15 * math.cos(3 * a)
    scale = size * (0.81 + 0.19 * math.cos(a))
    half = int(scale + 3)
    ix, iy = round(x), round(y)
    mask = Image.new("L", (half * 8, half * 8))
    pen = ImageDraw.Draw(mask)
    for direction in [-1, 1]:
        length = 0.85 - direction * bank * 0.24
        profile = [
            (0, 0.02), (0.23, -0.21), (0.48, -0.32 + wing * 0.48), (1, -0.33 + wing),
            (0.53, -0.19 + wing * 0.5), (0.22, -0.08), (0.09, 0.09), (0, 0.16),
        ]
        pen.polygon([
            ((half + x - ix + direction * u * scale * length) * 4,
             (half + y - iy + (v + direction * u * bank) * scale) * 4) for u, v in profile
        ], fill=255)
    alpha = np.asarray(mask.resize((half * 2, half * 2), Image.Resampling.LANCZOS), dtype=np.float32) / 255
    patch = canvas[iy - half:iy + half, ix - half:ix + half]
    patch[:] = mix(patch, rgb("4a1a2a"), alpha * 0.87)


def spark(canvas, x, y, size, hue, intensity):
    r = math.ceil(size * 5)
    left, right = max(0, int(x) - r), min(W, int(x) + r + 1)
    top, bottom = max(0, int(y) - r), min(H, int(y) + r + 1)
    if left >= right or top >= bottom or intensity < 0.02:
        return
    d2 = ((X[left:right] - x)**2 + (np.arange(top, bottom)[:, None] - y)**2) / size**2
    alpha = np.exp(-d2) + 0.15 * np.exp(-d2 / 10)
    canvas[top:bottom, left:right] += hue * (alpha * intensity)[..., None]


def frame(t):
    canvas = backdrop.astype(np.float32)
    for blow in breeze:
        blow(canvas, t)
    for star_x, star_y, size, offset in stars:
        power = (1 - star_y / 323) * (0.47 + 0.22 * math.sin(TAU * (2 * t + offset)))
        spark(canvas, star_x, star_y, size, rgb("fffacf"), power)
    for x, y, size, phase, speed in sand:
        p = (t * speed + phase) % 1
        dx = 286 * (p - 0.5) + 9 * math.sin(TAU * (p + phase))
        dy = -98 * p + 18 * math.sin(TAU * (p + phase))
        power = math.sin(math.pi * p)**2 * (0.8 + 0.37 * math.sin(3 * TAU * p))
        spark(canvas, x + dx, y + dy, size, rgb("ffb13c"), power)
    for spec in [
        (-0.085, 429, 564, 17), (-0.072, 508, 591, 23), (-0.065, 464, 642, 13),
        (-0.052, 553, 627, 9), (-0.061, 617, 566, 10), (-0.098, 384, 511, 10),
    ]:
        bird(canvas, t, *spec)
    return np.clip(canvas, 0, 255).astype(np.uint8)


if __name__ == "__main__":
    backdrop, edges = landscape()
    breeze = wind()
    stars = [(rng.random() * W, rng.random() * 323, rng.uniform(0.42, 1.55), rng.random()) for _ in range(258)]
    sand = [(rng.uniform(-40, W + 40), rng.uniform(977, 1915), rng.uniform(0.7, 2.75),
             rng.random(), rng.integers(1, 4)) for _ in range(251)]
    first = frame(0)
    if len(sys.argv) > 1:
        Image.fromarray(first).save(sys.argv[1])
        raise SystemExit
    # The endpoint must match exactly. Encode the half-open interval [0, 1).
    assert np.array_equal(first, frame(1))
    Image.fromarray(first).save(RES / "drawable-nodpi/solstice.webp", quality=94, method=6)
    with subprocess.Popen([
        "ffmpeg", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24",
        "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-", "-an", "-c:v", "libx264", "-crf", "19",
        "-threads", "4", "-preset", "medium", "-profile:v", "high", "-level:v", "4.0",
        "-pix_fmt", "yuv420p", "-vf", "scale=out_color_matrix=bt709", "-colorspace", "bt709",
        "-color_primaries", "bt709", "-color_trc", "bt709", "-movflags", "+faststart",
        "-g", "48", str(RES / "raw/solstice.mp4"),
    ], stdin=subprocess.PIPE) as encoder:
        for i in range(FRAMES):
            encoder.stdin.write(first if i == 0 else frame(i / FRAMES))
            if i % FPS == 0:
                print(f"Rendered {i // FPS} seconds", flush=True)
    if encoder.returncode:
        raise SystemExit(encoder.returncode)
