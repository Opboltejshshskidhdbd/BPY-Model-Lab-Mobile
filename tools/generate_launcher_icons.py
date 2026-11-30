#!/usr/bin/env python3
"""
Generates the BPy Model Lab launcher icons and the app mark.

Why a script instead of a design file? Termux has no PIL / ImageMagick, so this writes
the PNG bytes by hand using only the standard library (`zlib` for the compressed pixel
data, `struct` for the chunk headers).

Why a script rather than hand-drawn vectors? Because the launcher icon has two forms —
the Android 8+ adaptive icon (vector drawables) and the legacy bitmaps for Android 7 —
and they must be the same drawing. One source of truth generates both, so they cannot
drift apart.

Run it from the project root:

    python3 tools/generate_launcher_icons.py

It writes:
    app/src/main/res/drawable/ic_launcher_background.xml
    app/src/main/res/drawable/ic_launcher_foreground.xml
    app/src/main/res/drawable/ic_launcher_monochrome.xml
    app/src/main/res/mipmap-<density>/ic_launcher.png
    app/src/main/res/mipmap-<density>/ic_launcher_round.png

The mark — "The Atelier B"
--------------------------
A bold geometric B in solid Blender Ember, extruded toward the lower right. The front
face is the one acting colour; the solid behind it is Panel Charcoal; a Hairline Umber
separates them. Depth here is a lightness step, exactly as it is everywhere else in the
app — never a shadow, never a gradient. The mark stands on Obsidian Ground.

The letter is constructed, not taken from a font. It is a stem and two D-shaped bowls
whose right ends are semicircles, with D-shaped counters to match, so the wall has the
same thickness all the way round and the letter stays legible at twenty-eight pixels.
The lower bowl is a touch larger than the upper one, which is what gives a B its stance.

The counters are cut out of the solid behind the letter, so they read as recesses rather
than as holes: the charcoal shows through them, not the ground.

A hairline isometric cube and a ground grid were tried around the letter and rejected —
their lines crossed it and muddied it. The geometry for both is still here, unused, so
the experiment is recorded rather than lost.

The geometry is constructed, not taken from a font: a stem and two semicircular bowls of
equal radius with a flat waist, and half-disc counters at the same centres. That keeps
the mark available in any weight and free of a font licence.

The rasteriser supersamples 4x4 per pixel. A naive point-in-polygon test leaves every
edge stair-stepped, which is what makes a generated icon look cheap; supersampling is
the difference between a mark that looks drawn and one that looks plotted.
"""

import math
import os
import struct
import zlib

# ----------------------------------------------------------------------
# Palette — The Dark Atelier (see DESIGN.md)
# ----------------------------------------------------------------------
GROUND = (0x10, 0x0D, 0x0A, 255)      # #100D0A  Obsidian Ground
EMBER = (0xF5, 0x79, 0x21, 255)       # #F57921  Blender Ember
UMBER = (0x4A, 0x3E, 0x32, 255)       # #4A3E32  Hairline Umber

DENSITIES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}

# The adaptive icon canvas is 108dp; only the centre 66dp is guaranteed visible.
ADAPTIVE_CANVAS = 108.0
ADAPTIVE_SAFE = 66.0

# Supersampling factor per axis. 4x4 = 16 samples per pixel.
SS = 4


# ----------------------------------------------------------------------
# Geometry — the mark, in a local space where the B is 33 wide and 60 tall
#
# The letter is built from primitives rather than a font: a stem, and two D-shaped
# bowls whose right ends are semicircles. The counters are D-shaped too, so the wall
# has the same thickness all the way round and the letter stays legible at twenty-eight
# pixels. The lower bowl is a touch larger than the upper one, which is what gives a B
# its stance.
# ----------------------------------------------------------------------
STEM_RIGHT = 8.0         # the stem's right edge
UPPER_ARC_X = 18.0        # where the upper bowl's semicircle is centred
UPPER_CY = 14.0
UPPER_BOWL_R = 14.0
LOWER_ARC_X = 18.0
LOWER_CY = 45.0
LOWER_BOWL_R = 15.0
UPPER_COUNTER_R = 7.0
LOWER_COUNTER_R = 7.5
B_WIDTH = 33.0
B_HEIGHT = 60.0


# The extrusion depth, in the B's local units. The letter's solid is pushed down and to
# the right; the face that comes forward is Ember and the sides are Panel Charcoal,
# separated by a hairline. That is the app's own depth language: a lightness step and a
# hairline, never a shadow.
EXTRUDE_X = 6.5
EXTRUDE_Y = 6.5
PANEL = (0x1D, 0x18, 0x13, 255)      # #1D1813  Panel Charcoal


def arc(cx, cy, r, a0, a1, steps=48):
    """Points along an arc, angles in degrees, measured from the positive x axis."""
    out = []
    for i in range(steps + 1):
        t = a0 + (a1 - a0) * i / steps
        rad = math.radians(t)
        out.append((cx + r * math.cos(rad), cy + r * math.sin(rad)))
    return out


def b_contours():
    """
    The B as three closed contours: the outer silhouette, and the two counters.

    The letter is constructed, not taken from a font, and every part of it is a primitive
    the app itself draws: a stem, and two D-shaped bowls whose right ends are semicircles.
    The counters are D-shaped too — a flat side against the stem and a semicircular end —
    so the wall has the same thickness all the way round.

    The earlier version used half-disc counters, which read as a lopsided D rather than a
    B. A D-shaped counter with a matching D-shaped bowl is what makes the letter legible
    at twenty-eight pixels.

    The silhouette is traced as one loop rather than a union, so the rasteriser never has
    to resolve overlapping shapes:

        stem top edge, upper bowl arc, the waist down the stem, lower bowl arc,
        the stem's bottom edge, and back up the stem's left edge.
    """
    outer = []
    outer.append((0.0, 0.0))
    outer.append((UPPER_ARC_X, 0.0))
    outer += arc(UPPER_ARC_X, UPPER_CY, UPPER_BOWL_R, -90, 90)       # upper bowl, right end
    outer.append((UPPER_ARC_X, UPPER_CY + UPPER_BOWL_R))
    outer.append((STEM_RIGHT, UPPER_CY + UPPER_BOWL_R))                # the waist
    outer.append((STEM_RIGHT, LOWER_CY - LOWER_BOWL_R))
    outer.append((LOWER_ARC_X, LOWER_CY - LOWER_BOWL_R))
    outer += arc(LOWER_ARC_X, LOWER_CY, LOWER_BOWL_R, -90, 90)       # lower bowl, right end
    outer.append((0.0, B_HEIGHT))
    outer.append((0.0, 0.0))

    # Counters: a flat side against the stem, and a semicircular end.
    upper_counter = [(STEM_RIGHT, UPPER_CY - UPPER_COUNTER_R),
                     (UPPER_ARC_X, UPPER_CY - UPPER_COUNTER_R)]
    upper_counter += arc(UPPER_ARC_X, UPPER_CY, UPPER_COUNTER_R, -90, 90)
    upper_counter.append((STEM_RIGHT, UPPER_CY + UPPER_COUNTER_R))

    lower_counter = [(STEM_RIGHT, LOWER_CY - LOWER_COUNTER_R),
                     (LOWER_ARC_X, LOWER_CY - LOWER_COUNTER_R)]
    lower_counter += arc(LOWER_ARC_X, LOWER_CY, LOWER_COUNTER_R, -90, 90)
    lower_counter.append((STEM_RIGHT, LOWER_CY + LOWER_COUNTER_R))

    return outer, upper_counter, lower_counter


def cage_contours(cx, cy, side, stroke=1.6):
    """
    The isometric cube, as six edges. A cube in isometric has three visible faces and
    the silhouette is a hexagon; the edges are the hexagon plus the three internal
    edges meeting at the near vertex.

    `cx, cy` is the cube's OPTICAL centre, not its top vertex: the silhouette runs
    from cy - h to cy + d + h, so the cube hangs lower than the point it is built
    from. Getting this wrong is what puts the letter in the corner of the cage.
    """
    w = side * math.cos(math.radians(30)) / 2.0
    h = side * 0.25
    d = side * 0.5

    # Solve for the origin that puts the silhouette's centre on (cx, cy).
    oy = cy - (d / 2.0)

    top = (cx, oy - h)
    upper_right = (cx + w, oy)
    lower_right = (cx + w, oy + d)
    bottom = (cx, oy + d + h)
    lower_left = (cx - w, oy + d)
    upper_left = (cx - w, oy)
    centre = (cx, oy + h)          # the near vertex, where the three edges meet

    return [
        [top, upper_right, lower_right, bottom, lower_left, upper_left, top],
        [centre, upper_right],
        [centre, lower_right],
        [centre, lower_left],
    ], stroke


# ----------------------------------------------------------------------
# Rasteriser
# ----------------------------------------------------------------------
def signed_area(contour):
    """Twice the signed area of a closed contour. Negative means clockwise on screen."""
    total = 0.0
    for i in range(len(contour) - 1):
        x0, y0 = contour[i]
        x1, y1 = contour[i + 1]
        total += x0 * y1 - x1 * y0
    return total


def normalize(contour):
    """Rewinds a contour so every shape is wound the same way."""
    return contour if signed_area(contour) > 0 else list(reversed(contour))


def fill_polygons(pixels, width, height, contours, colour, even_odd=True):
    """
    Fills a set of closed contours with a flat colour.

    With even_odd, overlapping contours make holes — that is how the B's counters are
    cut out of the letter. With the non-zero rule, overlapping shapes union instead,
    which is what a stroke needs: the quads and discs that make up a thick line
    overlap heavily, and an even-odd fill would XOR them into holes.

    Coverage is computed by supersampling, so the edges are smooth rather than
    stair-stepped.
    """
    # Normalise every edge into a list of (x0, y0, x1, y1).
    #
    # The closing edge matters. Without it a contour is an open polyline, the ray-crossing
    # count is off by that edge, and the fill spills outside the shape. The letter's own
    # contours happen to end where they begin, so they were unaffected; the quads that
    # make up a thick stroke were not, and they painted a band across the whole icon.
    edges = []
    for contour in contours:
        if len(contour) < 2:
            continue
        for i in range(len(contour) - 1):
            x0, y0 = contour[i]
            x1, y1 = contour[i + 1]
            if y0 == y1:
                continue
            edges.append((x0, y0, x1, y1))
        x0, y0 = contour[-1]
        x1, y1 = contour[0]
        if y0 != y1:
            edges.append((x0, y0, x1, y1))

    if not edges:
        return

    min_y = max(0, int(min(min(e[1], e[3]) for e in edges)))
    max_y = min(height - 1, int(max(max(e[1], e[3]) for e in edges)) + 1)

    inv = 1.0 / SS
    for py in range(min_y, max_y + 1):
        for px in range(width):
            hits = 0
            for sy in range(SS):
                y = py + (sy + 0.5) * inv
                for sx in range(SS):
                    x = px + (sx + 0.5) * inv
                    if even_odd:
                        inside = False
                        for (x0, y0, x1, y1) in edges:
                            if (y0 > y) != (y1 > y):
                                t = (y - y0) / (y1 - y0)
                                if x < x0 + t * (x1 - x0):
                                    inside = not inside
                    else:
                        winding = 0
                        for (x0, y0, x1, y1) in edges:
                            if (y0 > y) != (y1 > y):
                                t = (y - y0) / (y1 - y0)
                                if x < x0 + t * (x1 - x0):
                                    winding += 1 if y1 > y0 else -1
                        inside = winding != 0
                    if inside:
                        hits += 1
            if hits:
                alpha = hits / float(SS * SS)
                blend(pixels, px, py, colour, alpha)


def stroke_polylines(pixels, width, height, polylines, colour, stroke_width):
    """
    Draws polylines as round-capped strokes.

    Each segment becomes a quad and each joint a disc; every piece is filled with the
    non-zero rule so the pieces union instead of punching holes in each other.
    """
    hw = stroke_width / 2.0
    for line in polylines:
        for i in range(len(line) - 1):
            x0, y0 = line[i]
            x1, y1 = line[i + 1]
            dx, dy = x1 - x0, y1 - y0
            length = math.hypot(dx, dy)
            if length < 1e-6:
                continue
            nx, ny = -dy / length * hw, dx / length * hw
            fill_polygons(pixels, width, height, [normalize([
                (x0 + nx, y0 + ny), (x1 + nx, y1 + ny),
                (x1 - nx, y1 - ny), (x0 - nx, y0 - ny),
            ])], colour, even_odd=False)
            # Round the caps and joints.
            for (cx, cy) in ((x0, y0), (x1, y1)):
                fill_polygons(pixels, width, height,
                              [normalize(disc(cx, cy, hw))], colour, even_odd=False)


def floor_grid(cx, top_y, bottom_y, half_width, gap, row=0.28):
    """
    The atelier floor: Blender's viewport grid, seen in isometric.

    Two families of parallel lines at thirty degrees, crossing to make diamonds. It is
    the signature of a 3D viewport, and it is the only part of the mark that says
    "three dimensions" without touching the letter itself.

    The lines are clipped to a band below the letter, so the letter stands ON the floor
    rather than floating over it.
    """
    lines = []
    spread = (bottom_y - top_y) / max(row, 0.05)
    dx = math.cos(math.radians(30))
    dy = math.sin(math.radians(30))

    # Family one: running down to the right.
    x = cx - half_width - spread * dx
    while x <= cx + half_width + spread * dx:
        lines.append([(x, top_y), (x + spread * dx, top_y + spread * dy)])
        x += gap

    # Family two: running down to the left.
    x = cx - half_width - spread * dx
    while x <= cx + half_width + spread * dx:
        lines.append([(x, top_y), (x - spread * dx, top_y + spread * dy)])
        x += gap

    return lines


def disc(cx, cy, r, steps=20):
    pts = [(cx, cy)]
    for i in range(steps + 1):
        t = 2 * math.pi * i / steps
        pts.append((cx + r * math.cos(t), cy + r * math.sin(t)))
    return pts


def blend(pixels, x, y, colour, alpha):
    if x < 0 or y < 0 or x >= len(pixels[0]) or y >= len(pixels):
        return
    dst = pixels[y][x]
    a = colour[3] / 255.0 * alpha
    out = []
    for i in range(3):
        out.append(int(round(colour[i] * a + dst[i] * (1 - a))))
    out.append(max(dst[3], int(round(255 * a + dst[3] * (1 - a)))))
    pixels[y][x] = tuple(out)


def fill_rect(pixels, width, height, colour):
    for y in range(height):
        for x in range(width):
            pixels[y][x] = colour


def fill_circle(pixels, width, height, cx, cy, r, colour):
    fill_polygons(pixels, width, height, [disc(cx, cy, r, steps=64)], colour,
                  even_odd=False)


# ----------------------------------------------------------------------
# Minimal PNG writer (RGBA, 8 bit)
# ----------------------------------------------------------------------
def write_png(path, width, height, pixels):
    raw = bytearray()
    for row in pixels:
        raw.append(0)  # filter type 0 (None) for every scanline
        for px in row:
            raw += struct.pack("4B", *px)

    def chunk(tag, data):
        return (
            struct.pack(">I", len(data))
            + tag
            + data
            + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
        )

    header = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    blob = (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        + chunk(b"IEND", b"")
    )

    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as handle:
        handle.write(blob)
    return len(blob)


# ----------------------------------------------------------------------
# The mark, placed
# ----------------------------------------------------------------------
def mark_layout(scale, cx, cy, cage_ratio=1.20):
    """
    Places the B and the cage, both centred on the same point.

    `scale` is the size of one unit of the B in pixels. The cage is an isometric cube
    whose optical centre matches the letter's, so the letter stands inside it rather
    than in a corner of it.
    """
    b_x = cx - B_WIDTH * scale / 2.0
    b_y = cy - B_HEIGHT * scale / 2.0

    def place(contour, dx=0.0, dy=0.0):
        return [(b_x + x * scale + dx * scale, b_y + y * scale + dy * scale)
                for (x, y) in contour]

    outer, upper, lower = b_contours()
    b_contours_placed = [place(outer), place(upper), place(lower)]

    # The solid behind the letter: the same silhouette, pushed back along the extrusion
    # vector and filled solid, so the letter's counters look into a recess rather than
    # through a hole.
    back = [place(outer, EXTRUDE_X, EXTRUDE_Y)]

    cage_side = B_HEIGHT * scale * cage_ratio
    cage, stroke = cage_contours(cx, cy, cage_side)
    return b_contours_placed, back, cage, stroke


def draw_mark(size, path, round_icon=False, monochrome=False):
    """
    Draws the full launcher icon: ground, then the cage, then the letter on top.

    The letter is drawn last so it occludes the cage — the B stands inside the cube
    rather than being pasted over it. The counters are even-odd holes, so the cage
    shows through them exactly as it would through the real openings of a solid.
    """
    pixels = [[(0, 0, 0, 0) for _ in range(size)] for _ in range(size)]

    # The legacy icon is a full-bleed square with the mark on it; the round variant
    # gets a disc. The adaptive icon's background is a separate vector drawable.
    if round_icon:
        fill_circle(pixels, size, size, size / 2.0, size / 2.0, size / 2.0 - 0.5, GROUND)
    else:
        fill_rect(pixels, size, size, GROUND)

    # The mark fills about 58% of the icon — the Android convention.
    scale = (size * 0.58) / B_HEIGHT
    b_contours_placed, back, cage, stroke = mark_layout(
        scale, size / 2.0, size / 2.0 - size * 0.045)

    hair = 1.6 * (size / 48.0)

    if monochrome:
        # A themed icon is one colour, so the letter stands alone.
        fill_polygons(pixels, size, size, b_contours_placed, (255, 255, 255, 255),
                      even_odd=True)
        return write_png(path, size, size, pixels)

    # The solid behind the letter, with a hairline around it.
    stroke_polylines(pixels, size, size, [back[0] + [back[0][0]]], UMBER, hair)
    fill_polygons(pixels, size, size, back, PANEL, even_odd=False)

    # The letter on top: Ember, with its counters cut out.
    fill_polygons(pixels, size, size, b_contours_placed, EMBER, even_odd=True)

    return write_png(path, size, size, pixels)


# ----------------------------------------------------------------------
# VectorDrawable output
# ----------------------------------------------------------------------
def path_data(contours, close=True):
    """Turns contours into SVG path data for the VectorDrawable."""
    parts = []
    for contour in contours:
        if not contour:
            continue
        x0, y0 = contour[0]
        parts.append("M%.2f,%.2f" % (x0, y0))
        for (x, y) in contour[1:]:
            parts.append("L%.2f,%.2f" % (x, y))
        if close:
            parts.append("Z")
    return " ".join(parts)


def write_vectors(res):
    """Emits the adaptive icon's three vector drawables."""
    # The foreground is drawn on the 108dp canvas; the mark must stay inside the
    # centre 66dp so no launcher mask can clip it.
    scale = (ADAPTIVE_SAFE * 0.74) / B_HEIGHT
    b, back, cage, _ = mark_layout(
        scale, ADAPTIVE_CANVAS / 2.0, ADAPTIVE_CANVAS / 2.0 - ADAPTIVE_CANVAS * 0.035)

    foreground = '''<?xml version="1.0" encoding="utf-8"?>
<!-- The Atelier B: a bold geometric B extruded toward the lower right. The front face
     is Blender Ember, the solid behind it is Panel Charcoal, and a hairline separates
     them. Depth here is a lightness step, exactly as it is everywhere else in the app. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:pathData="%s"
        android:strokeColor="#4A3E32"
        android:strokeWidth="1.3"
        android:strokeLineJoin="round" />
    <path
        android:pathData="%s"
        android:fillColor="#1D1813" />
    <path
        android:pathData="%s"
        android:fillColor="#F57921"
        android:fillType="evenOdd" />
</vector>
''' % (path_data([back[0] + [back[0][0]]]), path_data(back), path_data(b))

    background = '''<?xml version="1.0" encoding="utf-8"?>
<!-- The room: Obsidian Ground, with a single hairline floor rule where the
     atelier's bench edge would be. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:pathData="M0,0h108v108h-108z"
        android:fillColor="#100D0A" />
    <path
        android:pathData="M18,86 L90,86"
        android:strokeColor="#2E241B"
        android:strokeWidth="1" />
</vector>
'''

    monochrome = '''<?xml version="1.0" encoding="utf-8"?>
<!-- The themed-icon variant: the letter alone, in one colour, because a monochrome
     icon cannot show a hairline cage beside a solid letter. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:pathData="%s"
        android:fillColor="#FFFFFF"
        android:fillType="evenOdd" />
</vector>
''' % path_data(b)

    # The in-app mark: the same drawing on a small tile of the room. The top bar is
    # Panel Charcoal, and the extrusion is Panel Charcoal too, so the mark needs its
    # own Obsidian Ground tile for the depth to read at all.
    tile = 28.0
    scale = (tile * 0.70) / (B_HEIGHT + EXTRUDE_Y)
    mark_w = (B_WIDTH + EXTRUDE_X) * scale
    mark_h = (B_HEIGHT + EXTRUDE_Y) * scale
    ox = (tile - mark_w) / 2.0
    oy = (tile - mark_h) / 2.0

    def tile_place(contour, dx=0.0, dy=0.0):
        return [(ox + x * scale + dx * scale, oy + y * scale + dy * scale)
                for (x, y) in contour]

    outer, upper, lower = b_contours()
    app_b = [tile_place(outer), tile_place(upper), tile_place(lower)]
    app_back = [tile_place(outer, EXTRUDE_X, EXTRUDE_Y)]

    app_mark = '''<?xml version="1.0" encoding="utf-8"?>
<!-- The Atelier B, small: a tile of the room with the extruded letter standing in it.
     The top bar is Panel Charcoal and the extrusion is Panel Charcoal, so the mark
     carries its own Obsidian Ground for the depth to read. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="28dp"
    android:height="28dp"
    android:viewportWidth="28"
    android:viewportHeight="28">
    <path
        android:pathData="M6,0 H22 A6,6 0 0 1 28,6 V22 A6,6 0 0 1 22,28 H6 A6,6 0 0 1 0,22 V6 A6,6 0 0 1 6,0 Z"
        android:fillColor="#100D0A" />
    <path
        android:pathData="%s"
        android:strokeColor="#4A3E32"
        android:strokeWidth="0.9"
        android:strokeLineJoin="round" />
    <path
        android:pathData="%s"
        android:fillColor="#1D1813" />
    <path
        android:pathData="%s"
        android:fillColor="#F57921"
        android:fillType="evenOdd" />
</vector>
''' % (path_data([app_back[0] + [app_back[0][0]]]), path_data(app_back),
       path_data(app_b))

    for name, body in (
        ("ic_launcher_foreground.xml", foreground),
        ("ic_launcher_background.xml", background),
        ("ic_launcher_monochrome.xml", monochrome),
        ("ic_app_mark.xml", app_mark),
    ):
        with open(os.path.join(res, "drawable", name), "w") as handle:
            handle.write(body)


# ----------------------------------------------------------------------
# A preview, so the mark can actually be looked at in a terminal
# ----------------------------------------------------------------------
def preview(size=44):
    """
    Renders the mark as text so it can actually be looked at in a terminal.

    The final composition is shown at three sizes, because a mark that only reads at
    192 pixels is not a mark. `#` is the ember letter, `,` the hairline, `:` the
    charcoal solid, and a space the ground.
    """
    variants = [(size, "44 px"), (48, "48 px"), (24, "24 px")]
    columns = []
    for px_size, name in variants:
        size = px_size
        pixels = [[(0, 0, 0, 0) for _ in range(size)] for _ in range(size)]
        fill_rect(pixels, size, size, GROUND)
        scale = (size * 0.58) / B_HEIGHT
        b, back, cage, _ = mark_layout(scale, size / 2.0, size / 2.0 - size * 0.045, 1.20)
        hair = max(1.0, 1.6 * size / 48.0)
        stroke_polylines(pixels, size, size, [back[0] + [back[0][0]]], UMBER, hair)
        fill_polygons(pixels, size, size, back, PANEL, even_odd=False)
        fill_polygons(pixels, size, size, b, EMBER, even_odd=True)

        lines = []
        for row in pixels:
            line = ""
            for px in row:
                r, g, bl, a = px
                if r > 180 and g > 80 and bl < 80:
                    line += "#"      # the ember letter
                elif r > 55 and g > 45 and bl > 35:
                    line += ","      # the hairline
                elif r > 20:
                    line += ":"      # the charcoal solid
                else:
                    line += " "      # the ground
            lines.append(line)
        columns.append((name, lines))

    tallest = max(len(lines) for _, lines in columns)
    out = []
    for row in range(tallest):
        parts = []
        for name, lines in columns:
            parts.append(lines[row] if row < len(lines) else " " * len(name))
        out.append("   ".join(parts))
    header = "   ".join(name.ljust(len(lines)) for name, lines in columns)
    return header + "\n" + "\n".join(out)


def main():
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    res = os.path.join(root, "app", "src", "main", "res")

    write_vectors(res)

    for density, size in DENSITIES.items():
        folder = os.path.join(res, f"mipmap-{density}")
        for name, round_icon in (("ic_launcher.png", False), ("ic_launcher_round.png", True)):
            path = os.path.join(folder, name)
            written = draw_mark(size, path, round_icon=round_icon)
            print(f"  {name:<22} {density:<8} {size}x{size}  ({written} bytes)")

    print()
    print(preview())
    print("\nDone. Launcher icons regenerated.")


if __name__ == "__main__":
    main()
