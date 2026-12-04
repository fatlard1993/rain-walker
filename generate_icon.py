#!/usr/bin/env python3
"""Generate Rain Walker's mod menu icon: enchanted boots on an ice platform in the rain.

The enchantment freezes a block of ice under your feet when you run or fall in the
rain, so the icon is that moment: a dark storm sky streaked with vanilla rain, a pair
of enchanted boots carrying the purple glint, and the ice (Blocks.ICE) they land on.
It pairs with Lava Walker's boots on a lava crust.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow,
the same script generated art approach as the rest of the suite. Deterministic:
re-running produces identical bytes. Source pixels are read straight out of the
vanilla Minecraft jar and scaled nearest neighbour, never smoothed.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""

import glob
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/rain-walker/icon.png")

CLEAR = (0, 0, 0, 0)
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


def over(dst, src):
    """src composited onto an opaque dst."""
    a = src[3] / 255.0
    return tuple(int(round(d * (1 - a) + s * a)) for d, s in zip(dst[:3], src[:3])) + (255,)


def add(px, glow, strength):
    """Additive light, the way the game lays its enchantment glint over an item."""
    return tuple(min(255, int(c + g * strength)) for c, g in zip(px[:3], glow[:3])) + (px[3],)


SKY = (0x2B, 0x2D, 0x33, 0xFF)       # storm grey
OUTLINE = (0x12, 0x13, 0x16, 0xFF)


def rain_runs():
    """The streaks in the vanilla rain texture, each as its column of pixels, longest
    first. The texture is mostly empty: in game many columns of it overlap, so the
    icon gathers its longer streaks rather than cropping one sparse window."""
    rain = vanilla("environment/rain.png")
    runs = []
    for x in range(64):
        y = 0
        while y < 256:
            if rain[y][x][3]:
                start = y
                while y < 256 and rain[y][x][3]:
                    y += 1
                if y - start >= 7:
                    runs.append([rain[k][x] for k in range(start, y)])
            else:
                y += 1
    runs.sort(key=lambda run: -len(run))
    return runs


# (grid column, top row) for each streak on the 32x32 rain grid; fixed so the
# icon is byte for byte reproducible
STREAKS = ((1, 3), (3, 19), (5, 9), (7, 25), (9, 1), (11, 14), (13, 22), (15, 6),
           (17, 17), (19, 27), (21, 2), (23, 12), (25, 21), (27, 7), (29, 16),
           (31, 0), (2, 29), (10, 28), (18, 30), (26, 30))


def rain_field(size=32):
    """size x size grid of rain-streak pixels (or None). Each streak pixel keeps its
    place and its strength along the streak, drawn brighter than the faint daylight
    blue of the texture so it reads on a storm sky."""
    runs = rain_runs()
    out = [[None] * size for _ in range(size)]
    for i, (column, top) in enumerate(STREAKS):
        for k, (r, g, b, a) in enumerate(runs[i % len(runs)]):
            y = top + k
            if y < size:
                strength = min(1.0, a / 200.0)
                out[y][column] = (min(255, r + 120), min(255, g + 125), min(255, b + 60),
                                  int(255 * strength))
    return out


GLINT = 0.7      # how strongly the glint lights the boots; enough to read purple at 32px


def glinted(item):
    """The item with the enchantment glint added over its opaque pixels: the glint
    texture's bright bands, slanted the way they sweep across a held item."""
    glint = vanilla("misc/enchanted_glint_item.png")
    out = []
    for y, row in enumerate(item):
        line = []
        for x, px in enumerate(row):
            if px[3] == 0:
                line.append(px)
            else:
                g = glint[(y * 4) % 128][(x * 6 + y * 6 + 20) % 128]
                line.append(add(px, g, GLINT))
        out.append(line)
    return out


def paint(canvas, sprite, left, top, n):
    for y, row in enumerate(sprite):
        for x, px in enumerate(row):
            if px[3]:
                for dy in range(n):
                    for dx in range(n):
                        canvas[top + y * n + dy][left + x * n + dx] = px


def stormy():
    canvas = [[SKY] * 128 for _ in range(128)]
    rain = rain_field(32)
    for y in range(128):
        for x in range(128):
            px = rain[y // 4][x // 4]
            if px:
                canvas[y][x] = over(SKY, px)
    return canvas


def shade(px, f):
    return tuple(min(255, int(c * f)) for c in px[:3]) + (255,)


def build_icon():
    """Boots and a slab of ice both at x6, rain at x4: the ice is a small platform
    as wide as the boots, hanging in the storm with rain falling past below it.
    The slab is lit the way the game lights a block: its top face full bright, its
    front face at 80%."""
    canvas = stormy()
    ice = vanilla("block/ice.png")
    n, left, top = 6, 16, 90
    rows = 4
    for y in range(top - 2, top + rows * n + 2):
        for x in range(left - 2, left + 16 * n + 2):
            canvas[y][x] = OUTLINE
    # rows 6-9 of the ice texture carry its bright streaks; drawn opaque, since
    # the block's own translucency would just show the storm through it
    for ty in range(rows):
        f = 1.0 if ty == 0 else 0.8
        for tx in range(16):
            px = shade(ice[ty + 6][tx], f)
            for dy in range(n):
                for dx in range(n):
                    canvas[top + ty * n + dy][left + tx * n + dx] = px
    paint(canvas, glinted(vanilla("item/iron_boots.png")), left, top - 13 * n, n)
    return canvas


if __name__ == "__main__":
    icon = build_icon()
    assert len(icon) == 128 and len(icon[0]) == 128, "mod menu icons are 128x128"
    write_png(OUT, icon)
