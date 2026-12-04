#!/usr/bin/env python3
"""Generate Dead Heads' mod menu icon: the moment after a death. A player
head sits on the stone where its owner fell, soul flames rising off it, a
couple of XP orbs (which the mod leaves to drop as vanilla does) beside it,
and the death compass in the foreground with its needle on the head.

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
OUT = os.path.join(HERE, "src/main/resources/assets/dead-heads/icon.png")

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


def scale(pixels, n):
    """Nearest neighbour only: these are pixel textures, never smooth them."""
    return [[px for px in row for _ in range(n)] for row in pixels for _ in range(n)]

def blank(width, height):
    return [[CLEAR] * width for _ in range(height)]

def blit(dst, src, dx, dy, sx=0, sy=0, w=None, h=None):
    """Copy a region of src onto dst, skipping fully transparent pixels."""
    h = h if h is not None else len(src)
    w = w if w is not None else len(src[0])
    for y in range(h):
        for x in range(w):
            px = src[sy + y][sx + x]
            if px[3] and 0 <= dy + y < len(dst) and 0 <= dx + x < len(dst[0]):
                dst[dy + y][dx + x] = px


def shade(px, f):
    r, g, b, a = px
    return (min(255, int(r * f)), min(255, int(g * f)), min(255, int(b * f)), a)


def tint(px, c):
    r, g, b, a = px
    return (r * c[0] // 255, g * c[1] // 255, b * c[2] // 255, a)


def face(dst, tex, rect, origin, U, V, f=1.0):
    """Map a texture rectangle onto the parallelogram origin + a*U + b*V by
    inverse affine sampling, nearest neighbour: one texel per U/V step."""
    u0, v0, w, h = rect
    ox, oy = origin
    det = U[0] * V[1] - U[1] * V[0]
    xs = [ox, ox + U[0] * w, ox + V[0] * h, ox + U[0] * w + V[0] * h]
    ys = [oy, oy + U[1] * w, oy + V[1] * h, oy + U[1] * w + V[1] * h]
    for y in range(max(0, int(min(ys))), min(len(dst), int(max(ys)) + 1)):
        for x in range(max(0, int(min(xs))), min(len(dst[0]), int(max(xs)) + 1)):
            px, py = x + 0.5 - ox, y + 0.5 - oy
            a = (px * V[1] - py * V[0]) / det
            b = (U[0] * py - U[1] * px) / det
            if 0 <= a < w and 0 <= b < h:
                c = tex[v0 + int(b)][u0 + int(a)]
                if c[3]:
                    dst[y][x] = shade(c, f)


def head(dst, skin, fx, fy, s, depth):
    """A player head in three-quarter (oblique) view, its front-bottom-left
    corner at (fx, fy): the face square on, the wearer's left side receding
    along depth, the top above. Skin layer then hat layer."""
    top_left = (fx, fy - 8 * s)
    top_right = (fx + 8 * s, fy - 8 * s)
    back_left = (fx + 8 * depth[0], fy - 8 * s + 8 * depth[1])
    for off in (0, 32):
        face(dst, skin, (8 + off, 8, 8, 8), top_left, (s, 0), (0, s), 1.0)
        face(dst, skin, (16 + off, 8, 8, 8), top_right, depth, (0, s), 0.72)
        face(dst, skin, (8 + off, 0, 8, 8), back_left, (s, 0),
             (-depth[0], -depth[1]), 1.12)


def outline(dst, sprite, colour):
    """A 1px outline on dst around the opaque pixels of sprite."""
    h, w = len(dst), len(dst[0])
    for y in range(h):
        for x in range(w):
            if sprite[y][x][3]:
                continue
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nx, ny = x + dx, y + dy
                if 0 <= nx < w and 0 <= ny < h and sprite[ny][nx][3]:
                    dst[y][x] = colour
                    break


def layer(dst, sprite):
    for y, row in enumerate(sprite):
        for x, px in enumerate(row):
            if px[3]:
                dst[y][x] = px


SIZE = 128
SKY = (18, 20, 34, 255)
HORIZON = 50
HEAD_AT, HEAD_SCALE, HEAD_DEPTH = (36, 106), 6, (3, -2)
FLAMES = ((48, 28, 2), (62, 12, 3), (84, 24, 2))    # x, y, scale
ORBS = ((1, 90, 98), (2, 104, 88), (0, 82, 108))  # cell, x, y
ORB_TINT = (190, 255, 60)      # the game tints the grey orb sheet green-yellow
COMPASS_FRAME, COMPASS_AT, COMPASS_SCALE = 19, (4, 94), 2   # needle up-right


def build_icon():
    canvas = blank(SIZE, SIZE)

    # night sky over a stone floor
    stone = vanilla("block/stone.png")
    for y in range(SIZE):
        for x in range(SIZE):
            canvas[y][x] = (SKY if y < HORIZON
                            else stone[((y - HORIZON) // 4) % 16][(x // 4) % 16])

    # soul flames rising off it, behind it so they come up from its top
    flame = vanilla("particle/soul_fire_flame.png")
    sprite = blank(SIZE, SIZE)
    for x, y, k in FLAMES:
        blit(sprite, scale(flame, k), x, y)
    layer(canvas, sprite)

    # the head where its owner fell
    skin = vanilla("entity/player/wide/steve.png")
    sprite = blank(SIZE, SIZE)
    head(sprite, skin, HEAD_AT[0], HEAD_AT[1], HEAD_SCALE, HEAD_DEPTH)
    outline(canvas, sprite, (20, 16, 20, 255))
    layer(canvas, sprite)

    # the XP orbs vanilla still drops
    orbs = vanilla("entity/experience/experience_orb.png")
    sprite = blank(SIZE, SIZE)
    for cell, x, y in ORBS:
        u, v = (cell % 4) * 16, (cell // 4) * 16
        blit(sprite, [[tint(p, ORB_TINT) for p in row[u:u + 16]]
                      for row in orbs[v:v + 16]], x, y)
    outline(canvas, sprite, (20, 30, 10, 255))
    layer(canvas, sprite)

    # the death compass, in hand, needle on the head
    compass = vanilla("item/compass_%02d.png" % COMPASS_FRAME)
    sprite = blank(SIZE, SIZE)
    blit(sprite, scale(compass, COMPASS_SCALE), COMPASS_AT[0], COMPASS_AT[1])
    layer(canvas, sprite)
    return canvas


if __name__ == "__main__":
    icon = build_icon()
    assert len(icon) == SIZE and len(icon[0]) == SIZE, "mod menu icons are 128x128"
    write_png(OUT, icon)
