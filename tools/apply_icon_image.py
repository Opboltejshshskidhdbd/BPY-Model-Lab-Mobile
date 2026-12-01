#!/usr/bin/env python3
"""
Applies a supplied PNG as the app's launcher icon.

Run it from the project root:

    python3 tools/apply_icon_image.py path/to/icon.png

What it writes
--------------
- Legacy icons at 48 / 72 / 96 / 144 / 192 px, in every mipmap density, composited on a
  background colour sampled from the artwork itself.
- `drawable-nodpi/ic_launcher_art.png`, the adaptive-icon foreground: a 108-dp canvas with
  the artwork scaled into the centre, so launchers that mask icons into circles, squircles
  and rounded squares never clip it.
- `drawable/ic_launcher_foreground.xml` and `ic_launcher_monochrome.xml`, which point at
  that bitmap. The monochrome layer is the same bitmap, because a themed icon tints the
  alpha channel and does not need a second drawing.
- `drawable/ic_launcher_background.xml`, a solid colour instead of the old vector.

Why hand-rolled: the environment has no Pillow or ImageMagick, and a launcher icon is a
resized PNG, which the standard library can do exactly. The decoder handles 8- and 16-bit
colour, palette images, alpha, and all five PNG row filters; it refuses interlaced files
and low bit depths with a clear message instead of a wrong icon.
"""

import os
import struct
import sys
import zlib


# ---------------------------------------------------------------------------
# PNG decoding
# ---------------------------------------------------------------------------

def read_png(path):
    data = open(path, "rb").read()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise SystemExit("Not a PNG file: %s" % path)

    width = height = None
    depth = ctype = interlace = None
    palette = None
    trns = None
    idat = b""

    i = 8
    while i < len(data):
        length = struct.unpack(">I", data[i:i + 4])[0]
        kind = data[i + 4:i + 8].decode("latin1")
        chunk = data[i + 8:i + 8 + length]
        if kind == "IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", chunk)
        elif kind == "PLTE":
            palette = chunk
        elif kind == "tRNS":
            trns = chunk
        elif kind == "IDAT":
            idat += chunk
        elif kind == "IEND":
            break
        i += 12 + length

    if interlace:
        raise SystemExit("Interlaced PNGs are not supported. Re-export the icon without interlacing.")
    if depth not in (8, 16):
        raise SystemExit("Bit depth %d is not supported. Re-export the icon as 8-bit RGB or RGBA." % depth)

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}.get(ctype)
    if channels is None:
        raise SystemExit("Unsupported colour type: %d" % ctype)

    raw = zlib.decompress(idat)
    stride = (width * channels * depth) // 8
    bytes_per_sample = depth // 8
    bpp = channels * bytes_per_sample

    # Each scanline is preceded by one filter byte.
    expected = (stride + 1) * height
    if len(raw) < expected:
        raise SystemExit("The PNG is truncated: expected %d bytes of pixels, found %d." % (expected, len(raw)))

    rows_bytes = []
    prev = bytearray(stride)
    offset = 0
    for _ in range(height):
        filter_type = raw[offset]
        line = bytearray(raw[offset + 1:offset + 1 + stride])
        offset += 1 + stride
        for x in range(stride):
            a = line[x - bpp] if x >= bpp else 0
            b = prev[x]
            c = prev[x - bpp] if x >= bpp else 0
            if filter_type == 1:
                line[x] = (line[x] + a) & 0xFF
            elif filter_type == 2:
                line[x] = (line[x] + b) & 0xFF
            elif filter_type == 3:
                line[x] = (line[x] + ((a + b) >> 1)) & 0xFF
            elif filter_type == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                predictor = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[x] = (line[x] + predictor) & 0xFF
        rows_bytes.append(line)
        prev = line

    # Expand to 8-bit RGBA.
    pixels = []
    for line in rows_bytes:
        row = []
        for x in range(width):
            base = x * bpp
            samples = []
            for ch in range(channels):
                if depth == 16:
                    samples.append(line[base + ch * 2])
                else:
                    samples.append(line[base + ch])
            if ctype == 6:
                rgba = tuple(samples)
            elif ctype == 2:
                rgba = (samples[0], samples[1], samples[2], 255)
            elif ctype == 0:
                rgba = (samples[0], samples[0], samples[0], 255)
            elif ctype == 4:
                rgba = (samples[0], samples[0], samples[0], samples[1])
            else:  # palette
                index = samples[0]
                if palette is None:
                    raise SystemExit("A palette PNG without a PLTE chunk.")
                r, g, b = palette[index * 3:index * 3 + 3]
                a = trns[index] if (trns is not None and index < len(trns)) else 255
                rgba = (r, g, b, a)
            if ctype in (0, 2) and trns is not None:
                # A single transparent colour can be named by tRNS.
                key = samples[0] if ctype == 0 else tuple(samples[:3])
                stored = trns[1] if ctype == 0 else tuple(trns[i * 2 + 1] for i in range(3))
                if key == stored:
                    rgba = (rgba[0], rgba[1], rgba[2], 0)
            row.append(rgba)
        pixels.append(row)
    return width, height, pixels


# ---------------------------------------------------------------------------
# PNG encoding
# ---------------------------------------------------------------------------

def write_png(path, width, height, pixels):
    raw = bytearray()
    for row in pixels:
        raw.append(0)
        for (r, g, b, a) in row:
            raw.extend((r & 255, g & 255, b & 255, a & 255))

    def chunk(kind, payload):
        body = kind + payload
        return struct.pack(">I", len(payload)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    header = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    data = b"\x89PNG\r\n\x1a\n"
    data += chunk(b"IHDR", header)
    data += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    data += chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)


# ---------------------------------------------------------------------------
# Resampling — an area average, which is what keeps small icons readable
# ---------------------------------------------------------------------------

def resize_box(src, sw, sh, dw, dh):
    out = []
    for y in range(dh):
        y0, y1 = y * sh / dh, (y + 1) * sh / dh
        row = []
        for x in range(dw):
            x0, x1 = x * sw / dw, (x + 1) * sw / dw
            r = g = b = a = 0.0
            for sy in range(int(y0), min(sh, int(y1) + 1)):
                fy = min(y1, sy + 1) - max(y0, sy)
                if fy <= 0:
                    continue
                for sx in range(int(x0), min(sw, int(x1) + 1)):
                    fx = min(x1, sx + 1) - max(x0, sx)
                    if fx <= 0:
                        continue
                    w = fx * fy
                    cr, cg, cb, ca = src[sy][sx]
                    # Premultiply alpha so transparent pixels do not bleed colour.
                    alpha = ca / 255.0
                    r += cr * alpha * w
                    g += cg * alpha * w
                    b += cb * alpha * w
                    a += ca * w
            if a > 0:
                inv = 255.0 / a
                row.append((min(255, round(r * inv)), min(255, round(g * inv)),
                            min(255, round(b * inv)), min(255, round(a))))
            else:
                row.append((0, 0, 0, 0))
        out.append(row)
    return out


def place(src, sw, sh, size, scale, background):
    """Puts the artwork on a square canvas, centred, at `scale` of the canvas."""
    target = max(1, round(size * scale))
    small = resize_box(src, sw, sh, target, target)
    offset = (size - target) // 2
    canvas = [[background for _ in range(size)] for _ in range(size)]
    for y in range(target):
        for x in range(target):
            canvas[offset + y][offset + x] = small[y][x]
    return canvas


def border_average(pixels, w, h):
    """The average colour of the artwork's border, for a background that belongs to it."""
    r = g = b = n = 0
    for y in range(h):
        for x in (0, w - 1):
            cr, cg, cb, ca = pixels[y][x]
            if ca > 200:
                r += cr; g += cg; b += cb; n += 1
    for x in range(w):
        for y in (0, h - 1):
            cr, cg, cb, ca = pixels[y][x]
            if ca > 200:
                r += cr; g += cg; b += cb; n += 1
    if n == 0:
        return (16, 13, 10, 255)
    return (round(r / n), round(g / n), round(b / n), 255)


def preview(pixels, w, h, width=56):
    """A tiny ASCII look at the artwork, so the result can be checked without an image viewer."""
    ramp = " .:-=+*#%@"
    small = resize_box(pixels, w, h, width, max(1, width // 2))
    for row in small:
        line = ""
        for (r, g, b, a) in row:
            lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) * (a / 255.0)
            line += ramp[min(9, int(lum / 256 * 10))]
        print("  " + line)


def main():
    source = sys.argv[1] if len(sys.argv) > 1 else "1796123416559-49525f4eced74f29bdda27e0f01aed14.png"
    if not os.path.exists(source):
        raise SystemExit("File not found: %s" % source)

    w, h, pixels = read_png(source)
    print("Source: %s  %dx%d" % (source, w, h))

    # Square up: a launcher icon is square, so the artwork is centred on a square of its
    # longest side rather than stretched.
    side = max(w, h)
    if side != w or side != h:
        squared = [[(0, 0, 0, 0) for _ in range(side)] for _ in range(side)]
        oy, ox = (side - h) // 2, (side - w) // 2
        for y in range(h):
            for x in range(w):
                squared[oy + y][ox + x] = pixels[y][x]
        pixels, w, h = squared, side, side

    background = border_average(pixels, w, h)
    print("Background sampled from the artwork: #%02X%02X%02X" % background[:3])
    print("\nArtwork, roughly:")
    preview(pixels, w, h)

    # Legacy icons: the artwork sits inside the background rather than being clipped.
    for density, size in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
        canvas = place(pixels, w, h, size, 0.80, background)
        for name in ("ic_launcher", "ic_launcher_round"):
            write_png("app/src/main/res/mipmap-%s/%s.png" % (density, name), size, size, canvas)
        print("  wrote mipmap-%s (%dpx)" % (density, size))

    # The adaptive foreground is the artwork alone, so the mask the launcher applies is
    # the only shape it gets. It is scaled into the safe zone.
    art = place(pixels, w, h, 432, 0.62, (0, 0, 0, 0))
    write_png("app/src/main/res/drawable-nodpi/ic_launcher_art.png", 432, 432, art)
    print("  wrote drawable-nodpi/ic_launcher_art.png (432px, artwork at 62%)")

    for name in ("ic_launcher_foreground", "ic_launcher_monochrome"):
        path = "app/src/main/res/drawable/%s.xml" % name
        with open(path, "w") as f:
            f.write(
                '<?xml version="1.0" encoding="utf-8"?>\n'
                '<!-- The supplied artwork, on the adaptive-icon foreground. %s. -->\n'
                '<bitmap xmlns:android="http://schemas.android.com/apk/res/android"\n'
                '    android:src="@drawable/ic_launcher_art"\n'
                '    android:gravity="center" />\n' % (
                    "The monochrome layer is the same bitmap: a themed icon tints the alpha"
                    if name == "ic_launcher_monochrome" else "Generated from the supplied PNG"
                )
            )
    print("  wrote the foreground and monochrome drawables")

    with open("app/src/main/res/drawable/ic_launcher_background.xml", "w") as f:
        f.write(
            '<?xml version="1.0" encoding="utf-8"?>\n'
            '<!-- A flat background sampled from the artwork, instead of the old vector. -->\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:width="108dp" android:height="108dp"\n'
            '    android:viewportWidth="108" android:viewportHeight="108">\n'
            '    <path android:pathData="M0,0h108v108h-108z"\n'
            '        android:fillColor="#%02X%02X%02X" />\n'
            '</vector>\n' % background[:3]
        )
    print("  wrote the background drawable")

    print("\nDone. The in-app mark in the top bar is unchanged; this is the launcher icon.")


if __name__ == "__main__":
    main()
