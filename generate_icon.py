#!/usr/bin/env python3
"""Generate Chest Utils' mod menu icon: three chests painted three dyes, red,
yellow and light blue, the near one open, and over them the row of buttons the
mod gives every chest: sort, dump into it, empty out of it. The two things the
mod does, in one picture.

The chests are vanilla's ChestModel (a 14x10x14 base, a 14x5x14 lid hinged at
the back, a 2x4x1 latch) drawn in the three-quarter view of an inventory
block, two screen pixels to a texel, every face cut from this mod's own dyed
chest atlases and never smoothed. The lid is a rotated box, so it can stand
open. The buttons are vanilla's button sprite with this mod's own icons, at
the same two pixels to a texel.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow,
the same script generated art approach as the rest of the suite.
Deterministic: re-running produces identical bytes.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""

import glob
import math
import os
import struct
import sys
import zipfile
import zlib


HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/chest-utils/icon.png")
TEXTURES = os.path.join(HERE, "src/main/resources/assets/chest-utils/textures")

_JAR = None


def minecraft_version():
    """The version this mod targets, so the icon is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with an argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if len(sys.argv) > 1:
        _JAR = sys.argv[1]
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))


def own(path):
    """Read one of this mod's own textures."""
    with open(os.path.join(TEXTURES, path), "rb") as f:
        return decode_png(f.read())


SIZE = 128
SCALE = 2
BG = (0x2A, 0x2E, 0x3A, 0xFF)
RIM = (0x10, 0x10, 0x14, 0xFF)
TOP, LEFT, RIGHT = 1.0, 0.82, 0.62


def shade(px, f):
    return (min(255, int(px[0] * f)), min(255, int(px[1] * f)),
            min(255, int(px[2] * f)), px[3])


def add(a, b):
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


class Scene:
    """The isometric view of a Minecraft inventory block: x runs down to the
    right, z down to the left, y up, SCALE screen pixels to a texel. Faces
    are textured parallelograms, so a lid can swing open; a depth buffer
    sorts what hides what."""

    def __init__(self, ox, oy):
        self.ox, self.oy = ox, oy
        self.px = [[BG] * SIZE for _ in range(SIZE)]
        self.depth = [[None] * SIZE for _ in range(SIZE)]

    def proj(self, p):
        x, y, z = p
        return ((x - z) * SCALE + self.ox, ((x + z) / 2 - y) * SCALE + self.oy)

    def quad(self, o, u, v, tex, rect, light):
        """The face o + a*u + b*v for a, b in [0, 1); rect = (u0, v0, w, h)
        is its texture region, a running along w and b down h."""
        p0 = self.proj(o)
        pu = self.proj(add(o, u))
        pv = self.proj(add(o, v))
        ux, uy = pu[0] - p0[0], pu[1] - p0[1]
        vx, vy = pv[0] - p0[0], pv[1] - p0[1]
        det = ux * vy - uy * vx
        if abs(det) < 1e-9:
            return
        d0, du, dv = sum(o), sum(u), sum(v)
        xs = (p0[0], pu[0], pv[0], pu[0] + vx)
        ys = (p0[1], pu[1], pv[1], pu[1] + vy)
        u0, v0, w, h = rect
        for sy in range(max(0, math.floor(min(ys))), min(SIZE, math.ceil(max(ys)) + 1)):
            for sx in range(max(0, math.floor(min(xs))), min(SIZE, math.ceil(max(xs)) + 1)):
                X, Y = sx + 0.5 - p0[0], sy + 0.5 - p0[1]
                a = (X * vy - Y * vx) / det
                b = (ux * Y - uy * X) / det
                if not (0 <= a < 1 and 0 <= b < 1):
                    continue
                c = tex[v0 + min(h - 1, int(b * h))][u0 + min(w - 1, int(a * w))]
                if c[3] < 128:
                    continue
                d = d0 + a * du + b * dv
                if self.depth[sy][sx] is None or d >= self.depth[sy][sx] - 1e-6:
                    self.depth[sy][sx] = d
                    self.px[sy][sx] = shade(c, light)

    def bounds(self):
        cells = [(x, y) for y in range(SIZE) for x in range(SIZE)
                 if self.depth[y][x] is not None]
        xs = [c[0] for c in cells]
        ys = [c[1] for c in cells]
        return min(xs), min(ys), max(xs), max(ys)

    def rimmed(self):
        """A dark rim round everything drawn, so it holds at 32px."""
        out = [row[:] for row in self.px]
        for y in range(SIZE):
            for x in range(SIZE):
                if self.depth[y][x] is None and any(
                        0 <= y + dy < SIZE and 0 <= x + dx < SIZE
                        and self.depth[y + dy][x + dx] is not None
                        for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1))):
                    out[y][x] = RIM
        return out


def chest(sc, tex, at, open_deg):
    """Vanilla's ChestModel in the cell whose corner is at: base 14x10x14,
    lid 14x5x14 from y 9 hinged along its back top edge and lifted open_deg,
    the latch 2x4x1 on the lid's front. Regions are the chest atlas's."""
    X, Y, Z = at
    o = (X + 1, Y, Z + 1)
    sc.quad(add(o, (0, 10, 0)), (14, 0, 0), (0, 0, 14), tex, (28, 19, 14, 14), TOP)
    sc.quad(add(o, (0, 10, 14)), (14, 0, 0), (0, -10, 0), tex, (14, 33, 14, 10), LEFT)
    sc.quad(add(o, (14, 10, 14)), (0, 0, -14), (0, -10, 0), tex, (0, 33, 14, 10), RIGHT)

    ang = math.radians(open_deg)
    py, pz = Y + 9, Z + 1

    def lift(p):
        y, z = p[1] - py, p[2] - pz
        c, s = math.cos(ang), math.sin(ang)
        return (p[0], py + z * s + y * c, pz + z * c - y * s)

    def face(o, u, v, rect, light):
        a = lift(o)
        sc.quad(a, sub(lift(add(o, u)), a), sub(lift(add(o, v)), a), tex, rect, light)

    lo = (X + 1, Y + 9, Z + 1)
    face(add(lo, (0, 5, 0)), (14, 0, 0), (0, 0, 14), (28, 0, 14, 14), TOP)
    face(lo, (14, 0, 0), (0, 0, 14), (14, 0, 14, 14), 0.9)
    face(add(lo, (0, 5, 14)), (14, 0, 0), (0, -5, 0), (14, 14, 14, 5), LEFT)
    face(add(lo, (14, 5, 14)), (0, 0, -14), (0, -5, 0), (0, 14, 14, 5), RIGHT)
    face(add(lo, (14, 5, 0)), (-14, 0, 0), (0, -5, 0), (42, 14, 14, 5), 0.7)
    face(add(lo, (0, 5, 0)), (0, 0, 14), (0, -5, 0), (28, 14, 14, 5), 0.6)
    k = (X + 7, Y + 7, Z + 15)
    face(add(k, (0, 4, 1)), (2, 0, 0), (0, -4, 0), (1, 1, 2, 4), LEFT)
    face(add(k, (2, 4, 1)), (0, 0, -1), (0, -4, 0), (3, 1, 1, 4), RIGHT)
    face(add(k, (0, 4, 0)), (2, 0, 0), (0, 0, 1), (1, 0, 2, 1), TOP)


CHESTS = (("red", (-18, 0, 0), 0), ("yellow", (0, 0, -18), 0),
          ("light_blue", (4, 0, 4), 75))
BUTTONS = ("icon_sort", "icon_in", "icon_out")


def button(px, x0, y0, face, sprite):
    """A 12-texel button: vanilla's button sprite cut down by its own
    nine-slice corners, this mod's 10px icon on it."""
    for y in range(12):
        for x in range(12):
            c = face[y if y < 6 else 20 - 12 + y][x if x < 6 else 200 - 12 + x]
            if 1 <= x <= 10 and 1 <= y <= 10 and sprite[y - 1][x - 1][3] > 128:
                c = sprite[y - 1][x - 1]
            for yy in range(SCALE):
                for xx in range(SCALE):
                    px[y0 + y * SCALE + yy][x0 + x * SCALE + xx] = c


def draw(ox, oy, dyes):
    sc = Scene(ox, oy)
    for name, at, ang in CHESTS:
        chest(sc, dyes[name], at, ang)
    return sc


def build_icon():
    dyes = {name: own("entity/chest/%s.png" % name) for name, _, _ in CHESTS}
    # Draw once to measure, then again centred under the button row.
    x0, y0, x1, y1 = draw(64, 64, dyes).bounds()
    sc = draw(64 + 64 - (x0 + x1) // 2, 64 + 64 - (y0 + y1) // 2 + 14, dyes)
    px = sc.rimmed()
    face = vanilla("gui/sprites/widget/button.png")
    step = 14 * SCALE
    left = 64 - (len(BUTTONS) * step - 2 * SCALE) // 2
    for i, name in enumerate(BUTTONS):
        button(px, left + i * step, 3, face, own("gui/sprites/%s.png" % name))
    return px


if __name__ == "__main__":
    icon = build_icon()
    assert len(icon) == SIZE and len(icon[0]) == SIZE, "mod menu icons are 128x128"
    write_png(OUT, icon)
