"""Render Aurora, an eight-second seamless loop of northern lights above a fjord.

Uses the dependencies listed in moonrise.py. Run python tools/artwork/aurora.py
to regenerate the video and poster, or supply a PNG path to see the first frame.
"""

import subprocess
import sys

import cv2
import numpy as np
from PIL import Image, ImageDraw

from moonrise import FPS, H, TAU, W, WATER, X, Y, base_dir, glow, make_waves, mix, noise, palette, pine, rgb, rng, sat

FRAMES = 8 * FPS


def firmament():
    sky = palette(Y, [(0, "020821"), (390, "091440"), (670, "0a2551"), (950, "1b758a"), (1120, "56edd6")])
    dust = noise(X, Y, 78)
    path = np.exp(-((X - Y * 0.92 - 120 + 17 * dust) / 190) ** 2)
    sky += (sat(0.42 + 0.3 * dust) * path)[..., None] * rgb("191d3f")
    for _ in range(5400):
        x, y = rng.uniform(0, W), rng.uniform(0, 920)
        power = rng.uniform(0.05, 0.7) * sat(1.27 - y / 760)
        if rng.random() < 0.42 and path[int(y), int(x)] < 0.21:
            continue
        glow(sky, x, y, power, rgb("b7e5ff"), rng.uniform(0.3, 1.17))
    for _ in range(26):
        x, y = rng.uniform(0, W), rng.uniform(0, 685)
        glow(sky, x, y, 0.87, rgb("fcfcff"), rng.uniform(1.0, 1.6), rng.uniform(1.6, 4.1))
        glow(sky, x, y, 0.56, rgb("5bb9ff"), 4.5)
    return sky


def ridge(terrain, points, snow_line, colors, roughness):
    # March a wind-eroded ridge towards the camera. Local slope determines
    # where snow settles and which faces catch the grazing blue light.
    z, x = np.mgrid[-50:540, 0:W].astype(np.float32)
    axis = x + noise(x, z, 116) * 10 + z * (x - 520) * 0.0012
    valley = noise(axis, z, 48, 0.32, 6, 0.5)
    elevation = np.interp(axis, *zip(*points)).astype(np.float32)
    elevation += np.abs(z) * 1.07 + roughness * (np.abs(valley) * 10 + noise(axis, z, 60) * 12)
    dz, dx = np.gradient(cv2.GaussianBlur(elevation, (0, 0), 1.1))
    slope = np.sqrt(1 + dx * dx + dz * dz)
    light = sat((0.45 - dx + dz * 0.15) / slope)
    snow = sat((snow_line - elevation + 40 * valley) / 92) * sat(1.38 - 0.36 * slope + 0.3 * valley)
    dark, rock, blue, ice = map(rgb, colors)
    color = mix(mix(dark, rock, light), mix(blue, ice, light), snow)
    height = np.full(W, WATER, np.int32)
    for index in reversed(range(len(z))):
        top = np.minimum(height, np.round(elevation[index]).astype(np.int32))
        for dy in range(np.max(height - top)):
            columns = np.flatnonzero(height > top + dy)
            terrain[top[columns] + dy, columns, :3] = color[index, columns]
            terrain[top[columns] + dy, columns, 3] = 1
        height = top


def coast():
    hills = np.zeros((WATER, W, 4), np.float32)
    ridge(hills, [(0, 760), (255, 951), (509, 926), (690, 877), (780, 926), (1020, 785)],
          1080, ["154784", "35689e", "3b80b5", "89fdda"], 0.77)
    ridge(hills, [(0, 867), (110, 830), (159, 871), (242, 757), (301, 721), (383, 622),
                  (437, 750), (512, 823), (571, 939), (790, 1054), (1080, 1059)],
          990, ["071542", "104783", "2255a1", "9bfde4"], 1.05)
    ridge(hills, [(0, 1069), (400, 1083), (683, 980), (814, 856), (879, 905), (1079, 628)],
          970, ["060e31", "102861", "13357a", "64decf"], 0.93)
    # Light scattered through a bank of mist
    fog = sat((Y - 900) / 225 + noise(X, Y, 28, 6, 5) * 0.05)
    hills[..., :3] = mix(hills[..., :3], rgb("417fb1"), fog)
    for size, contour, color in [
        (11, [(0, 943), (229, 1020), (530, 1075), (820, 1059), (1080, 992)], "103563"),
        (18, [(0, 956), (220, 1057), (565, 1109), (834, 1090), (1080, 1016)], "081b46"),
        (41, [(0, 1020), (335, 1102), (661, 1150), (889, 1110), (1080, 1071)], "040e30"),
    ]:
        h = np.interp(np.arange(W), *zip(*contour)) + noise(X[:1], Y[:1], 36)[0] * size * 0.3
        mask = Image.new("L", (2 * W, WATER * 2))
        pen = ImageDraw.Draw(mask)
        pen.polygon([(0, WATER * 2)] + [(2 * x, 2 * y) for x, y in enumerate(h)] + [(2 * W, WATER * 2)], 255)
        for _ in range(900):
            x = rng.integers(W)
            pine(pen, x * 2, h[x] * 2 + 3, size * rng.uniform(0.8, 3.2), 255)
        trees = np.asarray(mask.resize((W, WATER), Image.Resampling.LANCZOS), np.float32)
        hills[..., :3] = mix(hills[..., :3], rgb(color), trees / 255)
    for bank, count in [(105, 8), (217, 4), (402, 7), (459, 13), (623, 2), (728, 17), (860, 4), (925, 6)]:
        for _ in range(count):
            x, y = rng.normal(bank, 28), rng.uniform(1102, WATER - 3)
            power = rng.uniform(0.35, 1.76)
            glow(hills[..., :3], x, y, power, rgb("ffba54"), rng.uniform(0.7, 1.53), 1.3)
            glow(hills[..., :3], x, y, power * 0.27, rgb("fa7434"), 5.3)
    return hills


def curtain(points, intensity):
    # The ionization front is a folded sheet. Closely spaced rays accumulate
    # at its turns. Give the thin filaments fine variation along the sheet.
    u = np.linspace(0, len(points) - 1, 4800, dtype=np.float32, endpoint=False)
    i = u.astype(np.int32)
    local = (u - i).astype(np.float32)[:, None]
    knots = np.array([points[0], *points, points[-1]], np.float32)
    a, b, c, d = [knots[i + k] for k in range(4)]
    path = b + 0.5 * local * (c - a + local * (2 * a - 5 * b + 4 * c - d + local * (-a + 3 * b - 3 * c + d)))
    keys = rng.random((1, 380), dtype=np.float32)
    bright = 0.36 + cv2.resize(keys, (u.size, 1), interpolation=cv2.INTER_CUBIC)[0] * 0.63
    return path[:, 0], path[:, 1], bright, intensity


def lights(t):
    line = np.zeros((WATER // 2, W + 400), np.float32)
    for x, y, bright, intensity in curtains:
        u = np.linspace(0, TAU, x.size, dtype=np.float32)
        bend = np.sin(u * 4 + t) + 0.36 * np.sin(u * 9 - t)
        xx = x + bend * 14 + np.cos(u * 2 + t) * 44
        yy = y + bend * 18 + np.sin(u * 12 + 2 * t) * 5 + np.cos(u * 23 + 3 * t) * 3
        # Straighten the field lines before integrating vertically.
        xx = 740 + (xx - 540) * 2000 / (yy + 1500)
        power = bright * (1.12 + np.cos(u * 5 - t) * 0.41 + np.sin(u * 11 + 2 * t) * 0.27)
        power *= intensity * np.minimum(1, np.abs(np.gradient(xx)) * 2 + 0.16)
        xi, yi = np.floor(xx).astype(np.int32), np.rint(yy / 2).astype(np.int32)
        valid = (xi >= 0) & (xi < W + 399)
        frac = xx - xi
        for dx, weight in [(0, 1 - frac), (1, frac)]:
            np.add.at(line, (yi[valid], xi[valid] + dx), (power * weight)[valid])
    # Oxygen emissions near the foot of each ray grade into blue and violet at altitude.
    out = np.zeros((*line.shape, 3), np.float32)
    for length, height, blur, color in [
        (47, 1, 3.4, "47be2d"), (151, 36, 1.8, "08ac39"), (241, 148, 4.0, "292a52")
    ]:
        d = np.arange(-45, 331, dtype=np.float32) * 2
        kernel = np.exp(-((d - height) / length) ** 2) * sat((d + 9) / 32)
        rays = cv2.filter2D(line, -1, kernel[:, None], anchor=(0, 45), borderType=cv2.BORDER_CONSTANT)
        rays = cv2.GaussianBlur(rays, (0, 0), blur, sigmaY=2)
        out += (1 - np.exp(-rays[..., None] * 0.29)) * rgb(color)
    bloom = cv2.resize(out, (185, WATER // 8), interpolation=cv2.INTER_AREA)
    out += 0.32 * cv2.resize(cv2.GaussianBlur(bloom, (0, 0), 7.5), (out.shape[1], out.shape[0]))
    field_x = 740 + (X - 540) * 2000 / (Y + 1500)
    return cv2.remap(out, field_x, Y / 2, cv2.INTER_LINEAR)


def frame(t):
    """Every movement completes an integer number of periods from t = 0 to t = 1."""
    phase = t * TAU
    sky = mix(stars + lights(phase), hills[..., :3], hills[..., 3])
    waves = np.zeros_like(u)
    across = np.zeros_like(u)
    for i, (frequency, cosine, sine) in enumerate(ripples):
        c, s = np.cos(phase * frequency), np.sin(phase * frequency)
        waves += cosine * c + sine * s
        across += (cosine * s - sine * c) * (-1 if i % 2 else 1)
    dx = u + across * (2 + 19 * depth)
    dy = WATER - v - 2 + waves * (3 + 40 * depth)
    reflected = cv2.remap(cv2.GaussianBlur(sky, (0, 0), 2.0), dx, dy,
                          cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT)
    water = reflected * (0.8 - 0.44 * depth)[..., None] + rgb("03051a")
    water += (waves * 8)[..., None] * [0.3, 1.1, 1.3]
    glint = cv2.remap(shimmer, dx, v, cv2.INTER_LINEAR)
    water += (glint * sat(waves * 1.8 - 0.2))[..., None] * rgb("ff8c24")
    # Soften bright subpixel glints before encoding to avoid shimmering edges.
    water = cv2.GaussianBlur(water, (0, 0), 0.76)
    return np.clip(np.vstack([sky, water]), 0, 255).astype(np.uint8)


if __name__ == "__main__":
    stars = firmament()
    hills = coast()
    curtains = [
        curtain([(-280, 597), (111, 520), (367, 351), (704, 187), (875, 281),
                 (723, 463), (471, 614), (604, 721), (932, 625), (1370, 310)], 1.29),
        curtain([(-225, 617), (214, 778), (597, 884), (989, 754), (1390, 558)], 0.39),
    ]
    ripples, depth, v, u = make_waves()
    ripples = ripples[:6]
    windows = cv2.GaussianBlur(hills[-16:, :, 0].max(axis=0), (1, 0), 7).ravel()
    shimmer = sat(windows / 200) * np.exp(-v / 94)
    first = frame(0)
    if len(sys.argv) > 1:
        Image.fromarray(first).save(sys.argv[1])
        raise SystemExit
    Image.fromarray(first).save(base_dir / "drawable-nodpi/aurora.webp", quality=95, method=6)
    with subprocess.Popen(
        ["ffmpeg", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24",
         "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-", "-an", "-c:v", "libx264",
         "-crf", "21", "-maxrate", "4600k", "-bufsize", "2800k",
         "-threads", "4", "-preset", "medium", "-profile:v", "high",
         "-level:v", "4.0", "-pix_fmt", "yuv420p", "-vf", "scale=out_color_matrix=bt709",
         "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
         "-movflags", "+faststart", "-g", "48", str(base_dir / "raw/aurora.mp4")],
        stdin=subprocess.PIPE,
    ) as ffmpeg:
        for n in range(FRAMES):
            ffmpeg.stdin.write(first if n == 0 else frame(n / FRAMES))
            if n % FPS == 0:
                print(f"Rendered {n // FPS} seconds", flush=True)
    if ffmpeg.returncode:
        raise SystemExit(ffmpeg.returncode)
