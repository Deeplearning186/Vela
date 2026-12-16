"""Render the original Moonrise wallpaper outside the app, with no external media.

The checked-in video and poster are ready to use. To regenerate them, install
Python 3.9+, NumPy, OpenCV, Pillow and FFmpeg with libx264, then run
    python tools/artwork/moonrise.py
To inspect one frame without replacing the assets, specify a destination
    python tools/artwork/moonrise.py preview.png

The scene uses a fixed random seed. Reference dependencies are numpy 1.26.4,
opencv-python-headless 4.11.0.86 and Pillow 11.3.0.
"""

import math
from pathlib import Path
import subprocess
import sys

import cv2
import numpy as np
from PIL import Image, ImageDraw

cv2.setNumThreads(3)
rng = np.random.default_rng(1467)
W, H, WATER = 1080, 1920, 1116
MX, MY, MOON = 540, 640, 104
FPS, FRAMES = 24, 240
Y, X = np.mgrid[0:WATER, 0:W].astype(np.float32)
TAU = 2 * math.pi
base_dir = Path(__file__).resolve().parents[2] / "app/src/main/res"
video_file = base_dir / "raw/moonrise.mp4"
poster_file = base_dir / "drawable-nodpi/moonrise.webp"


def sat(t):
    return np.clip(t, 0, 1)


def rgb(value):
    return np.array(list(bytes.fromhex(value)), dtype=np.float32)


def mix(a, b, t):
    return a + (b - a) * np.expand_dims(sat(t), -1)


def palette(t, stops):
    pos, colors = zip(*stops)
    return np.stack([np.interp(t, pos, channel) for channel in zip(*map(rgb, colors))], axis=-1).astype(np.float32)


def noise(x, y, scale, stretch=1, octaves=6, decay=0.55):
    out = np.zeros(np.broadcast_shapes(x.shape, y.shape), np.float32)
    amplitude = 1
    for _ in range(octaves):
        xx = x / (scale * stretch)
        yy = y / scale
        w = int(xx.max() - xx.min()) + 8
        h = int(yy.max() - yy.min()) + 8
        grid = rng.standard_normal((h, w), dtype=np.float32)
        out += amplitude * cv2.remap(grid, xx - xx.min() + 2.25, yy - yy.min() + 2.66, cv2.INTER_CUBIC)
        scale /= 2.08
        amplitude *= decay
    return out


def glow(canvas, x, y, strength, hue, sigma, cross=0):
    side = int(4 * sigma + cross * 3 + 2)
    xl, xr = max(0, int(x) - side), min(canvas.shape[1], int(x) + side + 1)
    yt, yb = max(0, int(y) - side), min(canvas.shape[0], int(y) + side + 1)
    if xl >= xr or yt >= yb:
        return
    dx = np.arange(xl, xr, dtype=np.float32)[None, :] - x
    dy = np.arange(yt, yb, dtype=np.float32)[:, None] - y
    r2 = dx * dx + dy * dy
    factor = np.exp(-r2 * (0.5 / sigma**2))
    if cross > 0:
        factor += 0.68 * (
            np.exp(-np.abs(dx) * 1.75 - np.abs(dy) / cross) + np.exp(-np.abs(dy) * 1.75 - np.abs(dx) * 1.3 / cross)
        )
    canvas[yt:yb, xl:xr] += hue * (strength * factor[..., None])


def paint_sky():
    sky = palette(
        Y,
        [
            (0, "0c0e36"),
            (205, "252163"),
            (484, "5d4ea9"),
            (675, "b378ce"),
            (819, "fa98ad"),
            (975, "ffbc88"),
            (1100, "fff0b0"),
        ],
    )
    sky += (np.exp(-(((X - 515) / 420) ** 2)) * sat((Y - 400) / 430))[..., None] * rgb("233220")
    # Starlit dust
    dust = noise(X, Y, 140, 1, 7)
    strand = np.exp(-(((X + Y * 0.76 - 740 + dust * 36) / 143) ** 2)) * sat(1.2 - Y / 660)
    sky += (strand * sat(0.44 + 0.37 * dust))[..., None] * rgb("352653")
    sky += (noise(X, Y, 216, 2, 8) * 3)[..., None] * [1, 0.72, 1.2]
    for _ in range(4700):
        x, y = rng.uniform(0, W), rng.uniform(0, 830)
        power = rng.uniform(0.09, 0.8) * sat(1.32 - y / 575)
        if rng.random() > 0.55 and strand[int(y), int(x)] < 0.1:
            continue
        size = rng.uniform(0.29, 1.23) ** 1.55
        glow(sky, x, y, power, rgb("fff6ea") if rng.random() > 0.5 else rgb("b1dfff"), size)
    for x, y, size in [
        (87, 227, 3),
        (705, 148, 5),
        (365, 196, 3),
        (510, 373, 4),
        (189, 568, 5),
        (921, 232, 4),
        (828, 429, 7),
        (404, 458, 3),
        (274, 352, 6),
        (97, 60, 3),
        (441, 58, 3),
        (687, 510, 3),
        (1016, 531, 4),
    ]:
        twinkles.append((x, y, size, rng.random(), rng.integers(1, 5)))
    # Ivory moon and scattering
    dist = np.sqrt((X - MX) ** 2 + (Y - MY) ** 2)
    sky += np.exp(-np.maximum(0, dist - MOON) / 162)[..., None] * rgb("50331a")
    sky += np.exp(-np.maximum(0, dist - MOON) / 21)[..., None] * rgb("442421")
    sky = mix(sky, rgb("ffeec7"), np.exp(-np.abs(dist - MOON * 1.42) / 1.4) * 0.19)
    lunar = noise(X, Y, 24, 0.85, 6)
    sea = sat(lunar * 1.3 - 0.25) * sat(0.5 + noise(X, Y, 47, 1, 2) * 0.55)
    disc = mix(rgb("ffffdf"), rgb("ffcf9b"), 0.42 * sea + sat(0.12 * lunar + (dist / MOON) ** 5 * 0.28))
    disc = mix(disc, rgb("fffffa"), sat((dist - MOON + 8) / 6))
    sky = mix(sky, disc, MOON - dist + 0.5)
    # Sunset clouds, with backlit filaments
    for idx, (mid, size, aspect, threshold, height) in enumerate(
        [(511, 42, 4.8, 0.53, 198), (758, 68, 3, 0.12, 123), (870, 28, 6.8, -0.1, 93)]
    ):
        warp = noise(X, Y, 104, 3, 7)
        cy = Y - 0.1 * (X - 540) + warp * 14
        f = noise(X, cy, size, aspect, 7, 0.62)
        f -= ((cy - mid) / height) ** 2 + threshold
        f -= 1.96 * np.exp(-(((X - MX) / 227) ** 2))
        base = palette(Y, [(300, "6358a7"), (592, "a167ba"), (725, "ca72af"), (870, "ff9192"), (965, "ffa784")])
        light = palette(Y, [(300, "bc8fe0"), (592, "ffa0c4"), (760, "ffbeb3"), (900, "ffdf90")])
        edge = sat(0.18 - np.gradient(cv2.GaussianBlur(f, (0, 0), 4), axis=0) * 8 - 0.24 * f)
        clouds = mix(base, light, edge)
        alpha = sat(f * 5 + 0.35) * (0.42 if idx == 0 else 0.8)
        sky = mix(sky, clouds, alpha * sat((dist - MOON + 32) / 72))
    return sky


def draw_range(canvas, points, colors, ridge_scale, roughness, snow, haze):
    # Project an eroded 3D mountain ridge in fine depth slices.
    left, right, shadow, base, light, ice = map(rgb, colors)
    z, x = np.mgrid[-80:520, 0:W].astype(np.float32)
    jitter = noise(x, z, 42, 1, 5) * roughness * 11
    shift = noise(x, z, 150, 1, 4) * 12 + z * 0.002 * (x - 540)
    axis = x + shift + jitter * 0.57
    contour = np.interp(axis, *zip(*points)).astype(np.float32)
    trough = noise(axis, z, 35, 0.49, 6, 0.58)
    relief = roughness * (np.abs(trough) * 9 + noise(axis, z, 63, 1, 6, 0.56) * 11)
    depth = np.abs(z) * ridge_scale
    v = contour + depth + relief + jitter * 0.9
    smoothed = cv2.GaussianBlur(v, (0, 0), 1.15)
    dz, dx = np.gradient(smoothed)
    light_dir = np.where(x < 520, 1, -1)
    # Warm ridgelines, cool rock in shadow
    angle = (dx * light_dir - dz * 0.32 + 0.21) / np.sqrt(0.62 + dx * dx + dz * dz)
    shadow_mix = sat(0.25 + angle * 0.42 + 0.1 * trough)
    rock = mix(shadow, base, shadow_mix)
    ridge = sat((angle - 0.19 + trough * 0.065) * 2.35)
    frost = sat((snow - v + 27 * trough + 18 * jitter / 12) / 23)
    rock = mix(rock, left, frost * sat(0.45 + trough * 0.19 - 0.13 * dz))
    lit = mix(light, ice, frost)
    rock = mix(rock, lit, ridge * (0.34 + 0.57 * frost))
    rock = mix(rock, right, sat((v - haze[0]) / haze[1]) * 0.96)
    height = np.full(W, WATER, dtype=np.int32)
    mask = np.zeros(canvas.shape[:2], dtype=np.float32)
    # Each slice occludes lower surfaces at the same horizontal pixel.
    for row in range(len(v) - 1, -1, -1):
        top = np.clip(np.round(v[row]).astype(np.int32), 0, WATER)
        end = np.minimum(height, top + 50)
        while np.any(top < end):
            indices = np.where(top < end)[0]
            end[indices] -= 1
            canvas[end[indices], indices] = rock[row, indices]
            mask[end[indices], indices] = 1
        height = np.minimum(height, top)
    bloom = np.exp(-(((X - 530) / 270) ** 2) - ((Y - 1000) / 165) ** 2)
    canvas += (bloom * mask)[..., None] * [36, 22, 4]


def pine(pen, x, bottom, height, fill):
    top = bottom - height
    width = rng.uniform(0.1, 0.17) * height
    bend = rng.uniform(-0.03, 0.03) * height
    pen.line([(x, bottom), (x + bend, top)], fill, width=max(1, int(height / 155)))
    count = int(max(11, height * 0.34))
    for side in [-1, 1]:
        for i in range(1, count):
            p = i / count * 0.93
            xx = x + (1 - p) * bend
            yy = top + height * p
            span = side * width * p**0.69 * rng.uniform(0.26, 1.15)
            end = yy + abs(span) * rng.uniform(0.2, 0.89)
            pen.polygon(
                [
                    (xx, yy),
                    (xx + span * 0.71, end),
                    (xx + span, end - 0.16 * abs(span)),
                    (xx + span * 0.57, end + 0.17 * abs(span)),
                    (xx, yy + height * 0.035),
                ],
                fill,
            )
            if height > 110:
                for _ in range(6):
                    frac = rng.random()
                    p1, p2 = xx + frac * span, yy + (end - yy) * frac
                    pen.line(
                        [
                            (p1, p2),
                            (p1 + span * rng.uniform(0.07, 0.52), p2 + abs(span) * rng.uniform(-0.17, 0.36)),
                        ],
                        fill,
                        width=max(1, int(height / 175)),
                    )


def forest_layer(canvas, points, color, mist_color, size, density):
    heights = np.interp(np.arange(W), *zip(*points))
    heights += noise(X[:1], Y[:1], 46, 1, 6)[0] * (size * 0.19)
    layer = Image.new("L", (W * 2, WATER * 2))
    pen = ImageDraw.Draw(layer)
    pen.polygon(
        [(0, WATER * 2)] + [(x * 2, int(y * 2)) for x, y in enumerate(heights)] + [(W * 2, WATER * 2)], 255
    )
    for _ in range(density):
        x = rng.integers(W)
        if heights[x] <= WATER + 10:
            pine(pen, x * 2, 2 * heights[x] + 5, rng.uniform(0.23, 1.44) * 2 * size, 255)
    silhouette = np.array(layer.resize((W, WATER), Image.Resampling.LANCZOS), np.float32) / 255
    fog = sat(1 - (WATER - Y) / 92 + noise(X, Y, 18, 7, 5) * 0.09)
    blend = mix(rgb(color), rgb(mist_color), fog)
    blend += np.exp(-(((X - 504) / 250) ** 2) - ((Y - 1070) / 150) ** 2)[..., None] * [47, 19, 5]
    canvas[:] = mix(canvas, blend, silhouette)


def landscape():
    scene = paint_sky()
    draw_range(
        scene,
        [(0, 810), (262, 876), (340, 800), (424, 852), (558, 921), (680, 821), (780, 861), (1079, 815)],
        ["eeb7dc", "ffb698", "995f9d", "db7baa", "f799a2", "ffdaad"],
        1.1,
        0.85,
        838,
        (837, 170),
    )
    draw_range(
        scene,
        [
            (0, 795),
            (65, 723),
            (98, 766),
            (173, 678),
            (229, 779),
            (260, 742),
            (358, 874),
            (427, 918),
            (576, 977),
            (632, 937),
            (699, 858),
            (726, 879),
            (852, 757),
            (896, 790),
            (982, 682),
            (1080, 721),
        ],
        ["ab8acc", "ef8eaf", "483e8c", "8459ab", "e780a6", "ffbfad"],
        1.18,
        1.16,
        804,
        (793, 206),
    )
    draw_range(
        scene,
        [
            (0, 734),
            (108, 832),
            (183, 850),
            (259, 919),
            (396, 979),
            (569, 1036),
            (685, 991),
            (840, 916),
            (898, 870),
            (946, 882),
            (1080, 799),
        ],
        ["836db0", "c680bf", "282c72", "554192", "ad679e", "f498a8"],
        1.35,
        0.8,
        773,
        (875, 198),
    )
    forest_layer(
        scene,
        [(0, 895), (289, 989), (396, 1014), (504, 1061), (627, 1047), (751, 995), (1080, 903)],
        "44337b",
        "f88ab7",
        8,
        1750,
    )
    forest_layer(
        scene,
        [(0, 955), (165, 1002), (315, 1021), (464, 1088), (538, 1081), (695, 1069), (879, 985), (1080, 957)],
        "2b2a62",
        "9768b0",
        17,
        1120,
    )
    forest_layer(
        scene,
        [
            (0, 1005),
            (176, 1039),
            (310, 1078),
            (429, 1100),
            (490, 1160),
            (602, 1150),
            (659, 1099),
            (834, 1064),
            (1080, 997),
        ],
        "171947",
        "55428e",
        28,
        777,
    )
    forest_layer(
        scene,
        [(0, 1050), (126, 1073), (279, 1106), (326, 1160), (740, 1160), (802, 1108), (945, 1077), (1080, 1035)],
        "101332",
        "282456",
        60,
        349,
    )
    return scene


def make_waves():
    # Sum traveling waves in perspective. Integrating over whole cycles guarantees an exact loop.
    v, u = np.mgrid[0 : H - WATER, 0:W].astype(np.float32)
    depth = v / (H - WATER)
    longitudinal = np.log1p(depth * 6) * 370
    lateral = (u - W / 2) * (1.14 - 0.46 * depth)
    waves = []
    for freq, length, power in [
        (2, 103, 0.4),
        (4, 60, 0.36),
        (5, 35, 0.38),
        (7, 19, 0.3),
        (9, 12, 0.28),
        (12, 8, 0.23),
        (15, 5, 0.16),
        (21, 3.5, 0.14),
    ]:
        c = np.zeros_like(u)
        s = np.zeros_like(u)
        for _ in range(16):
            k = rng.uniform(0.72, 1.6) * TAU / length
            phase = (
                k * (lateral * rng.uniform(-0.19, 0.19) + longitudinal * rng.choice([1, -1])) + rng.random() * TAU
            )
            c += np.cos(phase) * (power * 0.34)
            s += np.sin(phase) * (power * 0.34)
        waves.append((freq, c, s))
    return waves, depth, v, u


def reflect(sky, t):
    waves, depth, v, u = sea
    slope = np.zeros_like(v)
    across = np.zeros_like(v)
    for i, (freq, cosine, sine) in enumerate(waves):
        angle = t * freq * TAU
        c, s = math.cos(angle), math.sin(angle)
        slope += cosine * c + sine * s
        across += (sine * c - cosine * s) * (1 if i % 2 else -1)
    shift = slope * (2.5 + depth**0.95 * 71)
    dy = v + shift
    dx = u + across * (4 + depth * 40)
    remap = cv2.remap(
        cv2.GaussianBlur(np.minimum(sky, 255), (0, 0), 2.4, 4),
        dx,
        WATER - 1 - dy,
        cv2.INTER_LINEAR,
        borderMode=cv2.BORDER_REFLECT,
    )
    # Cool scattered light and warm glints on wave crests.
    water = remap * (0.86 - depth**1.52 * 0.62)[..., None] + rgb("090728")
    water += (slope * (5 + depth * 6))[..., None] * [0.86, 0.92, 1.71]
    water += (sat((remap[..., 1] - 175) / 60) * sat(depth * 1.65))[..., None] * [42, 4, -3]
    width = 22 + depth * 94
    glints = np.exp(-(((u - MX + across * 19) / width) ** 2) - ((dy - WATER + MY) / 270) ** 2)
    water += ((sat((slope - 0.22) * 2.45) ** 2 * 0.74 + 0.11) * glints)[..., None] * rgb("ffdf97")
    water += np.exp(-v / 116)[..., None] * rgb("100c26")
    strand = np.exp(-(((u - MX) / 121) ** 2) - ((v - 125) / 187) ** 2)
    water += (strand * (0.13 + sat((slope - 0.49) * 3.4) * 0.7))[..., None] * rgb("ffb470")
    water += np.exp(-v / 3)[..., None] * rgb("281a26")
    isles = cv2.remap(near, dx, 2 * shores - WATER - dy, cv2.INTER_LINEAR, borderMode=cv2.BORDER_CONSTANT)
    return mix(water, isles[..., :3] + rgb("100625"), isles[..., 3] / 265 * sat(1 - (v + WATER - shores) / 620))


def meteor(sky, t, x0, y0, distance, speed):
    if not 0 < t < 1:
        return
    vx = -distance
    vy = distance * speed
    x, y = x0 + vx * t, y0 + vy * t
    length = math.hypot(vx, vy)
    strength = math.sin(t * math.pi) ** 1.5
    glow(sky, x, y, strength, rgb("fffffa"), 2, 4)
    glow(sky, x, y, strength, rgb("826be4"), 7)
    x1, y1, x2, y2 = int(max(0, x - 6)), int(max(0, y - 133)), int(min(W, x + 250)), int(min(WATER, y + 6))
    if x1 >= x2 or y1 >= y2:
        return
    dx = X[y1:y2, x1:x2] - x
    dy = Y[y1:y2, x1:x2] - y
    tangent = -(dx * vx + dy * vy) / length
    normal = np.abs(dx * vy - dy * vx) / length
    tail = np.exp(-(normal**2) * 0.74) + 0.21 * np.exp(-(normal**2) / 24)
    tail *= sat(1 - tangent / 245) ** 2 * sat(tangent) * strength
    sky[y1:y2, x1:x2] += tail[..., None] * rgb("d6eaff")


def forest():
    stamp = Image.new("RGBA", (W * 2, H * 2))
    pen = ImageDraw.Draw(stamp)
    shores = np.zeros((H - WATER, W), dtype=np.float32)

    def island(points, color, bottom, trees):
        left, right = points[0][0], points[-1][0]
        shores[:, max(0, left - 180) : min(right + 180, W)] = bottom
        shape = []
        for x in range(left * 2, right * 2):
            y = np.interp(x / 2, *zip(*points))
            shape.append((x, int(y * 2 + rng.normal(0, 1.7))))
        pen.polygon(shape + [(right * 2, bottom * 2), (left * 2, bottom * 2)], color)
        for _ in range(80):
            x = rng.uniform(left, right)
            y = np.interp(x, *zip(*points))
            size = rng.uniform(2, 13) * sat((bottom - y) / 12)
            pen.ellipse((2 * x - size, 2 * y - size, 2 * x + size, min(2 * y + size, 2 * bottom)), color)
        for x, height in trees:
            base = np.interp(x, *zip(*points))
            pine(pen, x * 2, base * 2, height * 2, color)

    island(
        [(0, 1147), (50, 1171), (107, 1189), (156, 1197), (206, 1211), (259, 1216)],
        "#171341",
        1216,
        [
            (0, 421),
            (51, 289),
            (75, 244),
            (110, 133),
            (121, 178),
            (130, 131),
            (138, 206),
            (155, 122),
            (184, 106),
            (201, 65),
        ],
    )
    island(
        [(836, 1271), (891, 1260), (945, 1257), (995, 1214), (1050, 1198), (1080, 1198)],
        "#141235",
        1271,
        [
            (878, 137),
            (898, 101),
            (913, 185),
            (950, 243),
            (966, 190),
            (985, 381),
            (1026, 350),
            (1061, 469),
            (1073, 322),
        ],
    )
    island(
        [(0, 1255), (31, 1272), (84, 1275), (129, 1308), (170, 1314), (186, 1324), (218, 1326)],
        "#0d0d28",
        1326,
        [(19, 533), (43, 236), (77, 287), (114, 222), (137, 128), (152, 201), (171, 145)],
    )
    return np.asarray(stamp.resize((W, H), Image.Resampling.LANCZOS), dtype=np.float32), shores


def frame(t):
    """At t = 1 all phases match t = 0. Encode only the half-open interval [0, 1)."""
    sky = backdrop.copy()
    for x, y, size, offset, freq in twinkles:
        power = math.sin((t * freq + offset) * TAU) * 0.38 + 0.74
        glow(sky, x, y, power, rgb("fff5ee"), 1.5, size)
        glow(sky, x, y, power, rgb("593666"), size * 0.88)
    meteor(sky, ((t + 0.043) % 1) / 0.118, 992, 297, 603, 0.52)
    meteor(sky, ((t - 0.454) % 1) / 0.095, 538, 64, 430, 0.56)
    picture = np.vstack([sky, reflect(sky, t)])
    picture = mix(picture, near[..., :3], near[..., 3] / 255)
    for x, y, size, offset, freq in fireflies:
        z = (t * freq + offset) % 1
        xx = x + math.sin((t + offset) * TAU) * 54 + math.cos(z * TAU) * 13
        yy = y - z * 150 - math.cos((t + offset) * TAU) * 16
        power = math.sin(math.pi * z) ** 2 * (math.sin(z * 10) ** 2 * 0.46 + 0.54)
        glow(picture, xx, yy, power, rgb("ffbb70"), size * 0.63, size * 0.68)
        glow(picture, xx, yy, power * 0.39, rgb("ff6948"), size * 2.3)
    return np.clip(picture, 0, 255).astype(np.uint8)


if __name__ == "__main__":
    twinkles = []
    backdrop = landscape()
    sea = make_waves()
    near, shores = forest()
    fireflies = [
        (rng.uniform(0, W), rng.uniform(950, 1900), rng.uniform(0.67, 4), rng.random(), rng.integers(1, 4))
        for _ in range(72)
    ]

    first = frame(0)
    if len(sys.argv) > 1:
        Image.fromarray(first).save(sys.argv[1])
        raise SystemExit
    poster_file.parent.mkdir(parents=True, exist_ok=True)
    video_file.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(first).save(poster_file, quality=95, method=6)
    with subprocess.Popen(
        [
            "ffmpeg",
            "-loglevel",
            "error",
            "-y",
            "-f",
            "rawvideo",
            "-pix_fmt",
            "rgb24",
            "-s",
            f"{W}x{H}",
            "-r",
            str(FPS),
            "-i",
            "-",
            "-an",
            "-c:v",
            "libx264",
            "-crf",
            "20",
            "-threads",
            "4",
            "-preset",
            "medium",
            "-profile:v",
            "high",
            "-level:v",
            "4.0",
            "-pix_fmt",
            "yuv420p",
            "-vf",
            "scale=out_color_matrix=bt709",
            "-colorspace",
            "bt709",
            "-color_primaries",
            "bt709",
            "-color_trc",
            "bt709",
            "-movflags",
            "+faststart",
            "-g",
            "48",
            str(video_file),
        ],
        stdin=subprocess.PIPE,
    ) as ffmpeg:
        for n in range(FRAMES):
            ffmpeg.stdin.write(first if n == 0 else frame(n / FRAMES))
            if n % FPS == 0:
                print(f"Rendered {n // FPS} seconds", flush=True)
    if ffmpeg.returncode:
        raise SystemExit(ffmpeg.returncode)
