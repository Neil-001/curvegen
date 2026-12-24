#!/usr/bin/env python3
"""Render the banner, divider and both copies of the mod icon with JDK 25 and Pillow."""

import json
import subprocess
import tempfile
import urllib.request
from bisect import bisect_left
from functools import cache
from itertools import pairwise
from math import cos, dist, pi, radians, sin
from os import pathsep
from pathlib import Path

from PIL import Image, ImageChops, ImageColor, ImageDraw, ImageFilter, ImageFont

ART = Path(__file__).resolve().parent
ROOT = ART.parents[1]
MEDIA = ART.parent / "media"
FONT_URL = "https://raw.githubusercontent.com/google/fonts/8ccda7bf739842777d42661d1b384b926194e24b/ofl/russoone/RussoOne-Regular.ttf"
WIDTH, HEIGHT = 1280, 480
CELLS = 19
CELL = 22
STAGE = 520, HEIGHT
CX, CY = 260, 235
PINK = "ff426d"
BASE = "161e2a"


def rgb(c):
    return ImageColor.getrgb("#" + c) if isinstance(c, str) else c


def mix(c, b, f):
    return tuple(round(i + (j - i) * f) for i, j in zip(rgb(c), rgb(b)))


def shade(c, f):
    return tuple(min(255, max(0, round(i * f))) for i in rgb(c))


def color(pal, k):
    p = max(0, min(1, k)) * (len(pal) - 1)
    start = min(int(p), len(pal) - 2)
    return mix(pal[start], pal[start + 1], p - start)


def ease(t):
    t = max(0, min(1, t))
    return t * t * (3 - 2 * t)


def arclength(path, number=240):
    """Match points by distance along the curve so the morph keeps moving at a steady speed."""
    d = [0]
    for a, b in pairwise(path):
        d.append(d[-1] + dist(a, b))
    result = []
    for i in range(number + 1):
        t = d[-1] * i / number
        k = min(len(d) - 1, max(1, bisect_left(d, t)))
        u = (t - d[k - 1]) / (d[k] - d[k - 1])
        result.append(tuple(p + (q - p) * u for p, q in zip(path[k - 1], path[k])))
    return result


def heart():
    # The diagonal runs at 45 degrees so stairs meet evenly at the tip.
    tip, corner, w, y, high, notch = 6.82, 5.65, 7.55, -2.55, 6.95, -3.25

    def cubic(a, b, c, d, t):
        return (1 - t) ** 3 * a + 3 * (1 - t) ** 2 * t * b + 3 * (1 - t) * t * t * c + t**3 * d

    side = []
    for points in [
        ((0, tip), (-1, tip - 1), (1 - corner, tip + 1 - corner), (-corner, tip - corner)),
        ((-corner, tip - corner), (-corner - 1, tip - corner - 1), (-w, y + 1.5), (-w, y)),
        ((-w, y), (-w, -high - 0.55), (-w * 0.43, -high - 1.25), (0, notch)),
    ]:
        for i in range(120):
            side.append(tuple(cubic(*v, i / 120) for v in zip(*points)))
    return arclength(side + [(0, notch)] + [(-x, y) for x, y in reversed(side)])


HEART = heart()
CIRCLE = [(7 * cos(pi * (0.5 + j / 120)), 7 * sin(pi * (0.5 + j / 120))) for j in range(241)]


def lerp(a, b, t):
    return a + (b - a) * t


def morph(a, b, t):
    return [(lerp(x, X, t), lerp(y, Y, t)) for (x, y), (X, Y) in zip(a, b)]


def grid(size, cx, cy, s):
    im = Image.new("RGB", size, rgb(BASE))
    d = ImageDraw.Draw(im)
    for x in range(cx % s, size[0], s):
        d.line((x, 0, x, size[1]), fill="#303c4b" if (x - cx) % (5 * s) else "#3b495a")
    for y in range(cy % s, size[1], s):
        d.line((0, y, size[0], y), fill="#303c4b" if (y - cy) % (5 * s) else "#3b495a")
    return im


def backdrop():
    bg = grid((WIDTH, HEIGHT), CX - CELL // 2, CY - CELL // 2, CELL)
    font = Path(tempfile.gettempdir()) / "curvegen-art" / "RussoOne-Regular.ttf"
    if not font.exists():
        font.parent.mkdir(exist_ok=True)
        with urllib.request.urlopen(FONT_URL, timeout=30) as response:
            font.write_bytes(response.read())
    d = ImageDraw.Draw(bg)
    for line, size, y in [("Curve", 161, 156), ("Generator", 139, 310)]:
        face = ImageFont.truetype(font, size)
        left, top, _, bottom = face.getbbox(line)
        # Russo One leaves just one pixel between the shoulder of the r and the v.
        runs = [("Cur", 0), ("ve", face.getlength("Cur") + 8)] if line == "Curve" else [(line, 0)]
        for offset in range(9, -1, -1):
            for text, dx in runs:
                d.text(
                    (522 - left + dx, y - (top + bottom) // 2 + offset),
                    text,
                    font=face,
                    fill="#f4f8ff" if offset == 0 else "#667792",
                )
    return bg


def stroke(im, pts, weight, tips):
    if weight < 0.04:
        return
    w = 3
    box = Image.new("RGBA", (im.width * w, im.height * w))
    d = ImageDraw.Draw(box)
    line = [(round(w * x), round(w * y)) for x, y in pts]
    for thickness, c in [(11, "742540"), (8, PINK)]:
        d.line(line, fill=rgb(c), width=max(1, round(thickness * w * weight)), joint="curve")
    if tips > 0.04:
        for x, y in (line[0], line[-1]):
            for radius, c in [(13, "73233f"), (11, PINK), (6, "fff9ef")]:
                q = round(radius * w * tips)
                d.ellipse((x - q, y - q, x + q, y + q), rgb(c))
    box = box.resize(im.size, Image.Resampling.LANCZOS)
    im.alpha_composite(box)


@cache
def masks(rects, s, depth):
    """Outline the union of a block’s rectangles so stairs have no internal seams."""
    m = Image.new("L", (s + 2, s + 2 + depth))
    side = Image.new("L", m.size)
    for a, b, e, f in rects:
        x, y = 1 + round(a * s / 16), 1 + s - round(f * s / 16)
        w, h = round(e * s / 16), s - round(b * s / 16)
        ImageDraw.Draw(m).rectangle((x, y, w, h), 255)
        ImageDraw.Draw(side).rectangle((x, y, w, h + depth), 255)
    inner = m.filter(ImageFilter.MinFilter(3))
    high = ImageChops.subtract(inner, ImageChops.offset(inner, 0, 2))
    low = ImageChops.subtract(inner, ImageChops.offset(inner, 0, -1))
    return side, side.filter(ImageFilter.MinFilter(3)), m, inner, high, low


def block(im, rects, x, y, s, c, depth, brick=0):
    side, inside, front, face, hi, lo = masks(rects, s, depth)
    tile = Image.new("RGBA", side.size)
    box = (0, 0, *side.size)
    for m, col in [
        (side, shade(c, 0.42)),
        (inside, shade(c, 0.61)),
        (front, shade(c, 0.59)),
        (face, c),
        (hi, mix(c, "ffffff", 0.42)),
        (lo, shade(c, 0.86)),
    ]:
        tile.paste(rgb(col) + (255,), box, m)
    if brick:
        mortar = tile.copy()
        d = ImageDraw.Draw(mortar)
        grout = mix(c, "ffe7bf", brick)
        for i in (1, 12):
            d.line((1, i, 22, i), fill=grout, width=2)
            d.line((i, i, i, i + 10), fill=grout, width=2)
        tile.paste(mortar, mask=front)
    im.paste(tile, (x - 1, y - 1), tile)


def projection(cx, cy, s, yaw, pitch, roll):
    u, v, w = map(radians, (yaw, pitch, roll))

    def project(x, y, z):
        a = x * cos(u) - z * sin(u)
        b = (x * sin(u) + z * cos(u)) * sin(v) - y * cos(v)
        return (cx + s * (a * cos(w) - b * sin(w)), cy + s * (b * cos(w) + a * sin(w)))

    return project


def model(size, blocks, cx, cy, s, yaw, pitch, roll, paint):
    # Keep a block ID per pixel. Two faces of the same stair share an outline.
    SCALE = 2
    im = Image.new("RGB", (size[0] * SCALE, size[1] * SCALE))
    ids = Image.new("RGB", im.size)
    face, tag = ImageDraw.Draw(im), ImageDraw.Draw(ids)
    project = projection(cx * SCALE, cy * SCALE, s * SCALE, yaw, pitch, roll)
    for idx, (x, y, z, boxes) in enumerate(sorted(blocks, key=lambda b: sum(b[:3])), 1):
        c = paint(x, y, z)
        # Draw lower corners before the slab that hides their tops on upside-down stairs.
        for box in sorted(boxes, key=lambda box: (box[1], box[0], box[2])):
            a, b, h, e, f, g = box

            def p(i, j, k, x=x, y=y, z=z):
                return project(x - 0.5 + i / 16, y - 0.5 + j / 16, z - 0.5 + k / 16)

            A, B, C, U, V, X, Y = p(a, b, g), p(e, b, g), p(e, f, g), p(a, f, g), p(e, b, h), p(e, f, h), p(a, f, h)
            for pts, light in [((B, V, X, C), 0.67), ((A, B, C, U), 0.89), ((U, C, X, Y), 1.12)]:
                face.polygon(pts, fill=shade(c, light))
                tag.polygon(pts, fill=idx)
    alpha = ids.convert("L", matrix=(1, 1, 1, 0)).point(lambda x: 255 if x else 0)
    border = Image.new("L", im.size)
    for dx, dy in [(0, 1), (1, 0), (-1, 0), (0, -1)]:
        diff = ImageChops.difference(ids, ImageChops.offset(ids, dx, dy)).convert("L", matrix=(1, 1, 1, 0))
        border = ImageChops.lighter(border, diff)
    im.paste(im.point(lambda x: x * 0.77), mask=border.point(lambda x: 255 if x else 0))
    im.putalpha(alpha)
    return im.resize(size, Image.Resampling.BOX)


class Artwork:
    def __init__(self, solver):
        self.solver = solver
        self.pieces = [
            (entry[0], tuple(map(tuple, entry[1]))) if entry else None for entry in json.loads(solver.stdout.readline())
        ]
        self.icon_grid = json.loads(solver.stdout.readline())
        line = json.loads(solver.stdout.readline())
        self.curve = list(zip(line[0::4] + [line[-2]], line[1::4] + [line[-1]]))
        self.home = arclength([((x - 8.1) * 1.23, (8.13 - y) * 1.23) for x, y in self.curve])
        self.wave = json.loads(solver.stdout.readline())
        self.ring = json.loads(solver.stdout.readline())

    def icon(self):
        img = grid((512, 512), 160, 160, 32)
        out = Image.new("RGBA", img.size)
        for i, p in reversed(list(enumerate(self.icon_grid))):
            if p:
                c, rects = self.pieces[p]
                block(out, rects, i % 16 * 32, (15 - i // 16) * 32, 32, c, 6)
        stroke(out, [(x * 32, (16 - y) * 32) for x, y in self.curve], 1, 1)
        img.paste(out, mask=out)
        img = img.resize((256, 256), Image.Resampling.LANCZOS)
        img.save(MEDIA / "icon.png")
        img.save(ROOT / "src/main/resources/assets/curvegen/icon.png")

    def divider(self):
        bar = Image.new("RGBA", (WIDTH, 112))
        for i, p in reversed(list(enumerate(self.wave))):
            if p:
                c, rects = self.pieces[p]
                block(bar, rects, 32 + 16 * (i % 76), 5 + 16 * (5 - i // 76), 16, c, 5)
        stroke(bar, [(32 + 8 * i, 53 - 16 * 1.72 * sin(i * 2 * pi / 76)) for i in range(153)], 0.56, 0.78)
        bar.save(MEDIA / "divider.png")

    def scene(self, path, width, fill, detailed):
        dim = CELLS * 16
        m = Image.new("L", (dim, dim), 0)
        d = ImageDraw.Draw(m)
        line = [(round(dim / 2 + x * 16), round(dim / 2 + y * 16)) for x, y in path]
        rad = round(width * 8)
        if fill > 0:
            inside = Image.new("L", m.size, 0)
            ImageDraw.Draw(inside).polygon(line, 1)
            y = round(dim * (1 - fill))
            m.paste(inside.crop((0, y, dim, dim)), (0, y))
        for x, y in line:
            d.ellipse((x - rad, y - rad, x + rad - 1, y + rad - 1), 1)
        self.solver.stdin.write(bytes([detailed]) + m.tobytes())
        self.solver.stdin.flush()
        return json.loads(self.solver.stdout.readline())

    def draw2(self, path, lw, red=0, fill=0, checks=0, bricks=0, sea=0, *, line, tips, layer=8, detailed=False):
        sc = self.scene(path, lw, fill, detailed)
        out = Image.new("RGBA", STAGE)
        for i, p in reversed(list(enumerate(sc))):
            if not p:
                continue
            x, y = i % CELLS, CELLS - 1 - i // CELLS
            c, rects = self.pieces[p]
            c = mix(c, color(["ff9186", "ff5165", "b92c62"], y / 18), red)
            if checks > (x + y * 0.35) / 25:
                c = "ffe3b6" if ((x + 1) // 2 + (y + 1) // 2) % 2 else "ec4a64"
            brick = bricks > (x + (18 - y) * 0.35) / 25
            if brick:
                c = color(["ffa453", "fa684b", "b4325c"], y / 18)
                brick = 1 - ease(sea * 2)
            if sea > 0:
                c = mix(c, color(["ffca5d", "52e6c2", "2784d1"], y / 18), sea)
            block(
                out,
                rects,
                CX + (x - 9) * CELL - CELL // 2,
                CY + (y - 9) * CELL - CELL // 2,
                CELL,
                c,
                max(1, round(layer)),
                brick,
            )
        stroke(out, [(CX + x * CELL, CY + y * CELL) for x, y in path], line, tips)
        return out

    def torus(self, t):
        lean = sin(t * pi) ** 2

        def paint(x, y, z):
            a = color(
                ["ffca5d", "52e6c2", "2784d1"], ((z * cos(pi / 2 * ease(t)) + x * sin(pi / 2 * ease(t))) + 9) / 18
            )
            b = color(["373faa", "2361c9", "26b8d7", "49deaf", "d4f687"], (y + 2) / 4)
            return mix(shade(a, 0.9), b, min(1, lean * 2.6))

        return model(STAGE, self.ring, CX, CY, CELL + 1.65 * lean, 90 * ease(t), 89.99 - 59 * lean, -22 * lean, paint)

    def frame(self, i):
        def phase(a, b):
            return ease((i - a) / (b - a))

        if i < 46:
            t = phase(14, 46)
            return self.draw2(
                morph(self.home, HEART, t),
                lerp(1.625, 1.88, t),
                red=phase(31, 46),
                line=1 - phase(39, 51),
                tips=1 - phase(36, 46),
                detailed=i < 35,
            )
        if i < 89:
            return self.draw2(
                HEART,
                1.88,
                red=1,
                fill=phase(45, 59),
                checks=phase(51, 68),
                bricks=phase(69, 85),
                line=1 - phase(39, 51),
                tips=0,
            )
        if i < 115:
            t = phase(89, 115)
            return self.draw2(
                morph(HEART, CIRCLE, t),
                lerp(1.88, 5, t),
                red=1,
                fill=1 - phase(89, 105),
                checks=1,
                bricks=1,
                sea=phase(94, 111),
                line=0,
                tips=0,
                layer=8 - 6 * t,
            )
        if i < 177:
            t = phase(115, 121) - phase(170, 177)
            ring = self.torus(max(0, min(1, (i - 120) / 51)))
            if t == 1:
                return ring
            flat = self.draw2(CIRCLE, 5, sea=1, line=0, tips=0, layer=2)
            return Image.blend(flat.convert("RGBa"), ring.convert("RGBa"), t).convert("RGBA")
        t = phase(177, 207)
        return self.draw2(
            morph(CIRCLE, self.home, t),
            lerp(5, 1.625, t),
            sea=1 - phase(178, 200),
            line=phase(176, 186),
            tips=phase(180, 195),
            layer=2 + 6 * t,
            detailed=i >= 196,
        )

    def banner(self):
        bg = backdrop()
        stages = []
        for i in range(210):
            obj = self.frame(i)
            img = bg.crop((0, 0, *STAGE))
            img.paste(obj, mask=obj)
            stages.append(img)

        def full(stage):
            fr = bg.copy()
            fr.paste(stage)
            return fr

        # Quantize against one palette so the grid and title stay still.
        palette = Image.new("RGB", (640, len(stages) * 100))
        for i, stage in enumerate(stages):
            palette.paste(full(stage).resize((640, 100), Image.Resampling.NEAREST), (0, i * 100))
        pal = palette.quantize(256, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE)
        frames = [full(stage).quantize(palette=pal, dither=Image.Dither.NONE) for stage in stages]
        out = MEDIA / "banner.gif"
        frames[0].save(out, save_all=True, append_images=frames[1:], loop=0, duration=40, optimize=False)


def main():
    subprocess.run([ROOT / "gradlew", ":core:classes"], cwd=ROOT, check=True)
    core = ROOT / "core/build/classes/java/main"
    with tempfile.TemporaryDirectory() as classes:
        subprocess.run(["javac", "-cp", core, "-d", classes, *ART.rglob("*.java")], check=True)
        with subprocess.Popen(
            ["java", "-cp", f"{core}{pathsep}{classes}", "Dump"], stdin=subprocess.PIPE, stdout=subprocess.PIPE
        ) as solver:
            art = Artwork(solver)
            art.banner()
            art.divider()
            art.icon()
        if solver.returncode:
            raise SystemExit(solver.returncode)


if __name__ == "__main__":
    main()
