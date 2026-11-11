# BPy Model Lab engine wrapper.
# Run by headless Blender as:  blender -b --python engine_wrapper.py
# Reads job.json next to this file, runs the user's script, post-processes the
# scene, exports a GLB and ALWAYS writes result.json last (the app polls for it).
#
# v5: pre-defined helper library (cube, beam, limb, make_mat, ...) available to every script
# v2: compatibility layer for scripts written for desktop Blender:
#  - blend-relative paths ("//file.fbx") are redirected to the output folder
#  - Cycles does not exist in this build: render.engine = 'CYCLES' becomes EEVEE and
#    scene.cycles.* / bpy.ops.render.render lines are skipped
#  - if the script stops with an error after building meshes, the GLB is still
#    exported and the problem is reported as a warning at the top of the logs
#  - extra files the script exported (FBX, OBJ, STL, ...) are listed in result.json
#  - v4: bpy.context.screen.areas (viewport setup at the end of many scripts) is skipped
#  - v3: undo is switched off (every bpy.ops call otherwise stores an undo step, which
#    makes scripts that create hundreds of objects very slow) and timings are logged

import io
import json
import os
import re
import sys
import time
import traceback


# ---------------------------------------------------------------------------
# v5: helper prelude. These names are pre-defined for every AI script, so the model
# does not have to spend tokens (and risk truncation) re-writing them. A script that
# defines its own function with the same name simply overrides it.
# ---------------------------------------------------------------------------
PRELUDE_SRC = r'''
import bpy
import bmesh
import math
import random
from math import pi, tau, sin, cos, tan, sqrt, radians, degrees, atan2, floor, ceil
from mathutils import Vector, Euler, Quaternion, Matrix


def lerp(a, b, t):
    return a + (b - a) * t


def clamp(x, lo=0.0, hi=1.0):
    return max(lo, min(hi, x))


def make_mat(name, color, metallic=0.0, roughness=0.6, emission=None, emission_strength=2.0, alpha=1.0):
    """Create (or reuse) a material with a real Principled BSDF so the GLB keeps colour."""
    m = bpy.data.materials.get(name)
    if m is None:
        m = bpy.data.materials.new(name)
    c = tuple(color)
    m.diffuse_color = (c[0], c[1], c[2], alpha)
    try:
        m.use_nodes = True
        b = next((n for n in m.node_tree.nodes if n.type == "BSDF_PRINCIPLED"), None)
        if b is not None:
            b.inputs["Base Color"].default_value = (c[0], c[1], c[2], 1.0)
            b.inputs["Metallic"].default_value = metallic
            b.inputs["Roughness"].default_value = roughness
            if alpha < 1.0:
                b.inputs["Alpha"].default_value = alpha
            if emission is not None:
                e = tuple(emission)
                b.inputs["Emission Color"].default_value = (e[0], e[1], e[2], 1.0)
                b.inputs["Emission Strength"].default_value = emission_strength
    except Exception as ex:
        print("[make_mat] node setup skipped for %s: %s" % (name, ex))
    return m


def _finish(name, mat, rot=None, scale=None, smooth=False):
    obj = bpy.context.active_object
    obj.name = name
    if obj.data is not None:
        obj.data.name = name
    if rot is not None:
        obj.rotation_euler = rot
    if scale is not None:
        obj.scale = scale
    if mat is not None:
        obj.data.materials.append(mat)
    if smooth:
        try:
            bpy.ops.object.shade_smooth()
        except Exception:
            pass
    return obj


def _aim(start, end):
    """Return (midpoint, length, euler) that orients a local +Z object from start to end."""
    a = Vector(start)
    b = Vector(end)
    d = b - a
    length = d.length
    if length < 1e-6:
        return (a + b) * 0.5, 1e-6, Euler((0.0, 0.0, 0.0))
    rot = Vector((0.0, 0.0, 1.0)).rotation_difference(d).to_euler()
    return (a + b) * 0.5, length, rot


def cube(name, loc, scale=(1, 1, 1), mat=None, bevel=0.0, rot=None):
    bpy.ops.mesh.primitive_cube_add(size=1.0, location=loc)
    obj = _finish(name, mat, rot=rot, scale=scale)
    if bevel and bevel > 0:
        try:
            md = obj.modifiers.new("Bevel", "BEVEL")
            md.width = bevel
            md.segments = 2
        except Exception:
            pass
    return obj


def cylinder(name, loc, radius=0.5, depth=1.0, vertices=24, mat=None, rot=None, scale=None, smooth=False):
    bpy.ops.mesh.primitive_cylinder_add(vertices=vertices, radius=radius, depth=depth, location=loc)
    return _finish(name, mat, rot=rot, scale=scale, smooth=smooth)


def cone(name, loc, radius1=1.0, radius2=0.0, depth=1.0, vertices=24, mat=None, rot=None, scale=None, smooth=False):
    """radius1 = bottom (-Z), radius2 = top (+Z). Use for every taper."""
    bpy.ops.mesh.primitive_cone_add(vertices=vertices, radius1=radius1, radius2=radius2, depth=depth, location=loc)
    return _finish(name, mat, rot=rot, scale=scale, smooth=smooth)


def uv_sphere(name, loc, radius=0.5, mat=None, scale=None, segments=24, rings=14, rot=None):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=segments, ring_count=rings, radius=radius, location=loc)
    return _finish(name, mat, rot=rot, scale=scale, smooth=True)


def ico(name, loc, scale=(1, 1, 1), mat=None, subdivisions=1, radius=1.0, rot=None):
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=subdivisions, radius=radius, location=loc)
    return _finish(name, mat, rot=rot, scale=scale)


def torus(name, loc, major_radius=1.0, minor_radius=0.25, mat=None, rot=None, major_segments=32, minor_segments=12):
    bpy.ops.mesh.primitive_torus_add(
        major_radius=major_radius,
        minor_radius=minor_radius,
        major_segments=major_segments,
        minor_segments=minor_segments,
        location=loc,
    )
    return _finish(name, mat, rot=rot, smooth=True)


def beam(name, start, end, width=0.1, depth=None, mat=None):
    """Box from start to end with zero gap (ribs, bones, rails, branches)."""
    if depth is None:
        depth = width
    mid, length, rot = _aim(start, end)
    bpy.ops.mesh.primitive_cube_add(size=1.0, location=mid)
    return _finish(name, mat, rot=rot, scale=(width, depth, length))


def limb(name, start, end, r1=0.1, r2=None, mat=None, vertices=12):
    """Tapered round bar from start (radius r1) to end (radius r2)."""
    if r2 is None:
        r2 = r1
    mid, length, rot = _aim(start, end)
    bpy.ops.mesh.primitive_cone_add(vertices=vertices, radius1=r1, radius2=r2, depth=length, location=mid)
    return _finish(name, mat, rot=rot)


def ring(name, center, radius, mat=None, segments=40, thickness=0.05):
    """Horizontal ring in the XY plane made of connected beams."""
    cx, cy, cz = center
    objs = []
    for i in range(segments):
        a = tau * i / segments
        b = tau * (i + 1) / segments
        p1 = (cx + cos(a) * radius, cy + sin(a) * radius, cz)
        p2 = (cx + cos(b) * radius, cy + sin(b) * radius, cz)
        objs.append(beam("%s_%d" % (name, i), p1, p2, thickness, thickness, mat))
    return objs


def parametric_profile(rings, segments=24, mat=None, name="Profile"):
    """rings = [(height, radius, twist_radians), ...] revolved around Z into a closed mesh."""
    verts = []
    faces = []
    n = len(rings)
    rings = [(q[0], q[1], (q[2] if len(q) > 2 else 0.0)) for q in rings]
    for h, r, t in rings:
        for i in range(segments):
            ang = (i / segments) * tau + t
            verts.append((r * cos(ang), r * sin(ang), h))
    for ri in range(n - 1):
        for i in range(segments):
            a = ri * segments + i
            b = ri * segments + (i + 1) % segments
            faces.append([a, b, b + segments, a + segments])
    if n > 0 and rings[0][1] > 0:
        faces.append(list(range(segments - 1, -1, -1)))
    if n > 1 and rings[-1][1] > 0:
        faces.append(list(range((n - 1) * segments, n * segments)))
    me = bpy.data.meshes.new(name)
    me.from_pydata(verts, [], faces)
    me.update()
    bm = bmesh.new()
    bm.from_mesh(me)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bm.to_mesh(me)
    bm.free()
    obj = bpy.data.objects.new(name, me)
    if mat is not None:
        me.materials.append(mat)
    bpy.context.scene.collection.objects.link(obj)
    return obj


def section(center, width, height, axis="Y", power=2.0, segments=24):
    """Closed cross-section loop (list of Vectors) around center.
    axis = direction the shape travels along ("Y": loop lies in X/Z, "X": in Y/Z, "Z": in X/Y).
    power 2 = ellipse, 3 to 5 = rounded box (car body, hull), larger = squarer."""
    c = Vector(center)
    pts = []
    e = 2.0 / max(power, 0.2)
    for i in range(segments):
        a = tau * i / segments
        u = cos(a)
        v = sin(a)
        du = (abs(u) ** e) * (1.0 if u >= 0 else -1.0) * width * 0.5
        dv = (abs(v) ** e) * (1.0 if v >= 0 else -1.0) * height * 0.5
        if axis.upper() == "Y":
            pts.append(Vector((c.x + du, c.y, c.z + dv)))
        elif axis.upper() == "X":
            pts.append(Vector((c.x, c.y + du, c.z + dv)))
        else:
            pts.append(Vector((c.x + du, c.y + dv, c.z)))
    return pts


def loft(name, sections, mat=None, caps=True, smooth=True):
    """Closed solid skinned through cross-sections (each a list of points, all the same length,
    same winding). Use for car bodies, hulls, fuselages, blades, bottles, limbs of creatures."""
    sections = [[tuple(Vector(p)) for p in sec] for sec in sections]
    n = len(sections[0])
    verts = []
    for sec in sections:
        if len(sec) != n:
            raise ValueError("loft: every section needs the same number of points")
        verts.extend(sec)
    faces = []
    for k in range(len(sections) - 1):
        for i in range(n):
            a = k * n + i
            b = k * n + (i + 1) % n
            faces.append([a, b, b + n, a + n])
    if caps:
        faces.append(list(range(n - 1, -1, -1)))
        faces.append(list(range((len(sections) - 1) * n, len(sections) * n)))
    me = bpy.data.meshes.new(name)
    me.from_pydata(verts, [], faces)
    me.update()
    try:
        bm = bmesh.new()
        bm.from_mesh(me)
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
        bm.to_mesh(me)
        bm.free()
    except Exception:
        pass
    # UVs: u runs around the section, v along the loft; caps are projected flat. Textured materials need these.
    try:
        S = len(sections)
        uvs = []
        for k in range(S - 1):
            for i in range(n):
                u0, u1, v0, v1 = i / n, (i + 1) / n, k / (S - 1), (k + 1) / (S - 1)
                uvs += [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
        if caps:
            for sec in (list(reversed(sections[0])), list(sections[-1])):
                ext = [max(p[a] for p in sec) - min(p[a] for p in sec) for a in range(3)]
                ax = sorted(range(3), key=lambda a: -ext[a])[:2]
                lo = [min(p[a] for p in sec) for a in ax]
                for p in sec:
                    uvs.append(((p[ax[0]] - lo[0]) / (ext[ax[0]] or 1.0), (p[ax[1]] - lo[1]) / (ext[ax[1]] or 1.0)))
        layer = me.uv_layers.new(name="UVMap")
        layer.data.foreach_set("uv", [c for uv in uvs for c in uv])
    except Exception as ex:
        print("[loft] uv generation skipped: %s" % ex)
    if smooth:
        for p in me.polygons:
            p.use_smooth = True
    obj = bpy.data.objects.new(name, me)
    if mat is not None:
        me.materials.append(mat)
    bpy.context.scene.collection.objects.link(obj)
    return obj


# ======================================================================================
# ORGANIC / GENERAL TOOLKIT: curves, tubes along a path, smoothing, mirroring, prisms.
# These are what sculpted models are made of (smooth variable-width tubes and rounded volumes), not boxes.
# ======================================================================================

def catmull(points, samples=6):
    """Smooth path through the given points (Catmull-Rom). Returns a list of Vectors (samples points per span)."""
    p = [Vector(q) for q in points]
    if len(p) < 3 or samples < 2:
        return p
    ext = [p[0] * 2 - p[1]] + p + [p[-1] * 2 - p[-2]]
    out = []
    for i in range(1, len(ext) - 2):
        p0, p1, p2, p3 = ext[i - 1], ext[i], ext[i + 1], ext[i + 2]
        for s in range(samples):
            t = s / float(samples)
            t2, t3 = t * t, t * t * t
            out.append(((p1 * 2) + (p2 - p0) * t + (p0 * 2 - p1 * 5 + p2 * 4 - p3) * t2 + (p1 * 3 - p0 - p2 * 3 + p3) * t3) * 0.5)
    out.append(p[-1])
    return out


def sweep(name, path, radii, mat=None, segments=16, power=2.0, aspect=1.0, caps=True, samples=6, smooth=True):
    """Variable-width solid tube along a smooth path: necks, tails, limbs, horns, branches, tentacles, hoses, pipes.
    path = list of (x, y, z) points (smoothed automatically). radii = list of radii spread evenly along the path
    (a number, or (width_radius, height_radius) tuples); aspect stretches the second radius; power 2 round, 3-4 squarish."""
    pts = catmull(path, samples) if len(path) >= 3 else [Vector(q) for q in path]
    n = len(pts)
    if n < 2:
        raise ValueError("sweep needs at least two path points")
    rr = list(radii) if isinstance(radii, (list, tuple)) else [radii]

    def rad(t):
        if len(rr) == 1:
            r = rr[0]
        else:
            f = t * (len(rr) - 1)
            i = min(int(f), len(rr) - 2)
            u = f - i
            a, b = rr[i], rr[i + 1]
            if isinstance(a, (list, tuple)):
                r = (a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u)
            else:
                r = a + (b - a) * u
        return (r[0], r[1]) if isinstance(r, (list, tuple)) else (r, r)

    tangents = []
    for i in range(n):
        a = pts[max(i - 1, 0)]
        b = pts[min(i + 1, n - 1)]
        d = b - a
        tangents.append(d.normalized() if d.length > 1e-9 else Vector((0, 0, 1)))
    up = Vector((0, 0, 1))
    if abs(tangents[0].dot(up)) > 0.95:
        up = Vector((1, 0, 0))
    nrm = tangents[0].cross(up).normalized()
    e = 2.0 / max(power, 0.2)
    sections = []
    for i in range(n):
        t = tangents[i]
        nrm = (nrm - t * nrm.dot(t))
        nrm = nrm.normalized() if nrm.length > 1e-9 else t.cross(Vector((0, 1, 0))).normalized()
        bi = t.cross(nrm).normalized()
        rx, ry = rad(i / float(n - 1))
        sec = []
        for k in range(segments):
            ang = tau * k / segments
            c, s = cos(ang), sin(ang)
            ex = (abs(c) ** e) * (1.0 if c >= 0 else -1.0)
            ey = (abs(s) ** e) * (1.0 if s >= 0 else -1.0)
            sec.append(pts[i] + nrm * (ex * rx) + bi * (ey * ry * aspect))
        sections.append(sec)
    return loft(name, sections, mat, caps=caps, smooth=smooth)


def subsurf(obj, levels=1, smooth=True):
    """Round off a low-poly block-out into smooth organic form (modifier, applied when the GLB is exported). levels 1-2."""
    md = obj.modifiers.new("Subsurf", "SUBSURF")
    md.levels = int(levels)
    md.render_levels = int(levels)
    if smooth:
        for p in obj.data.polygons:
            p.use_smooth = True
    return obj


def bevel(obj, width=0.01, segments=2):
    """Soften hard edges of any object (modifier applied at export): the single biggest realism boost for hard surfaces."""
    md = obj.modifiers.new("Bevel", "BEVEL")
    md.width = float(width)
    md.segments = int(segments)
    try:
        md.limit_method = "ANGLE"
    except Exception:
        pass
    return obj


def jitter(obj, amount=0.03, seed=1):
    """Randomly displace the vertices of a mesh (rocks, bark, rough ground, clay). Use on ico spheres or cubes with subdivisions."""
    rng = random.Random(seed)
    for v in obj.data.vertices:
        v.co.x += (rng.random() - 0.5) * 2 * amount
        v.co.y += (rng.random() - 0.5) * 2 * amount
        v.co.z += (rng.random() - 0.5) * 2 * amount
    obj.data.update()
    return obj


def _rotm(rot):
    rx, ry, rz = [float(a) for a in rot]
    cx, sx, cy, sy, cz, sz = cos(rx), sin(rx), cos(ry), sin(ry), cos(rz), sin(rz)
    return [[cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx],
            [sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx],
            [-sy, cy * sx, cy * cx]]


def mirror_x(obj, name=None, center_x=0.0):
    """Return a mirrored copy of obj across the plane x = center_x (default the YZ plane x = 0), same material.
    Build one side of anything symmetric (limbs, wings, horns, ears, legs) and mirror it; centre the model on X=0."""
    me = obj.data
    R = _rotm(obj.rotation_euler)
    s = obj.scale
    loc = obj.location
    verts = []
    for v in me.vertices:
        c = (v.co.x * s[0], v.co.y * s[1], v.co.z * s[2])
        w = [R[0][0] * c[0] + R[0][1] * c[1] + R[0][2] * c[2] + loc[0],
             R[1][0] * c[0] + R[1][1] * c[1] + R[1][2] * c[2] + loc[1],
             R[2][0] * c[0] + R[2][1] * c[1] + R[2][2] * c[2] + loc[2]]
        verts.append((2.0 * center_x - w[0], w[1], w[2]))
    faces = [list(reversed([i for i in p.vertices])) for p in me.polygons]
    new_me = bpy.data.meshes.new((name or obj.name) + "_mesh")
    new_me.from_pydata(verts, [], faces)
    new_me.update()
    try:
        if me.uv_layers and len(me.uv_layers) > 0:
            src = me.uv_layers[0].data
            flat = []
            for p in me.polygons:
                uvs = [(src[li].uv[0], src[li].uv[1]) for li in range(p.loop_start, p.loop_start + p.loop_total)]
                for u in reversed(uvs):
                    flat += [u[0], u[1]]
            layer = new_me.uv_layers.new(name="UVMap")
            layer.data.foreach_set("uv", flat)
    except Exception:
        pass
    for m in me.materials:
        new_me.materials.append(m)
    for p, q in zip(me.polygons, new_me.polygons):
        q.use_smooth = p.use_smooth
    o = bpy.data.objects.new(name or (obj.name + "_mirror"), new_me)
    bpy.context.scene.collection.objects.link(o)
    return o


def prism(name, outline, depth, mat=None, loc=(0, 0, 0), rot=None):
    """Solid plate: extrude a 2D outline [(x, y), ...] (counter-clockwise) by depth along Z. Armour plates, signs, blades, fins, wings."""
    pts = [(float(x), float(y)) for x, y in outline]
    n = len(pts)
    h = depth / 2.0
    verts = [(x, y, -h) for x, y in pts] + [(x, y, h) for x, y in pts]
    faces = [list(range(n - 1, -1, -1)), list(range(n, 2 * n))]
    for i in range(n):
        j = (i + 1) % n
        faces.append([i, j, n + j, n + i])
    me = bpy.data.meshes.new(name)
    me.from_pydata(verts, [], faces)
    me.update()
    try:
        xs = [p[0] for p in pts]
        ys = [p[1] for p in pts]
        dx, dy = (max(xs) - min(xs)) or 1.0, (max(ys) - min(ys)) or 1.0
        per = [math.hypot(pts[(i + 1) % n][0] - pts[i][0], pts[(i + 1) % n][1] - pts[i][1]) for i in range(n)]
        total = sum(per) or 1.0
        uvs = []
        for ring in (list(reversed(pts)), pts):
            for x, y in ring:
                uvs.append(((x - min(xs)) / dx, (y - min(ys)) / dy))
        acc = 0.0
        for i in range(n):
            u0, u1 = acc / total, (acc + per[i]) / total
            acc += per[i]
            uvs += [(u0, 0.0), (u1, 0.0), (u1, 1.0), (u0, 1.0)]
        layer = me.uv_layers.new(name="UVMap")
        layer.data.foreach_set("uv", [c for uv in uvs for c in uv])
    except Exception:
        pass
    obj = bpy.data.objects.new(name, me)
    obj.location = loc
    if rot is not None:
        obj.rotation_euler = rot
    if mat is not None:
        me.materials.append(mat)
    bpy.context.scene.collection.objects.link(obj)
    return obj


# ======================================================================================
# PROCEDURAL PBR TEXTURES (numpy). Real models get their realism from texture maps (normal, roughness, colour),
# not from polygon count. make_pbr builds all maps from one generated height field at runtime, so nothing is
# bundled in the app. If numpy or the node wiring fails it falls back to a plain make_mat material.
# ======================================================================================
try:
    import numpy as np
except Exception:
    np = None


def _grid(n):
    return np.arange(n, dtype=np.float32) / n


def _fbm(size, nx, ny, octaves, rng):
    """Tileable fractal value noise in [0,1]; nx, ny are base cells along x and y."""
    out = np.zeros((size, size), np.float32)
    amp, tot = 1.0, 0.0
    for o in range(octaves):
        cx, cy = max(2, int(nx * 2 ** o)), max(2, int(ny * 2 ** o))
        g = rng.random((cy + 1, cx + 1)).astype(np.float32)
        g[-1, :] = g[0, :]
        g[:, -1] = g[:, 0]
        ys = np.linspace(0, cy, size, endpoint=False)
        xs = np.linspace(0, cx, size, endpoint=False)
        y0, x0 = ys.astype(int), xs.astype(int)
        fy = (ys - y0)[:, None].astype(np.float32)
        fx = (xs - x0)[None, :].astype(np.float32)
        fy, fx = fy * fy * (3 - 2 * fy), fx * fx * (3 - 2 * fx)
        a, b = g[y0][:, x0], g[y0][:, x0 + 1]
        c, d = g[y0 + 1][:, x0], g[y0 + 1][:, x0 + 1]
        out += amp * (a * (1 - fx) * (1 - fy) + b * fx * (1 - fy) + c * (1 - fx) * fy + d * fx * fy)
        tot += amp
        amp *= 0.5
    return out / tot


def _norm01(h):
    lo, hi = float(h.min()), float(h.max())
    return (h - lo) / (hi - lo) if hi - lo > 1e-6 else np.zeros_like(h)


def _height(kind, size, tiles, seed, rotate=False):
    rng = np.random.default_rng(seed)
    tu, tv = float(tiles[0]), float(tiles[1])
    U = np.tile(_grid(size)[None, :], (size, 1)) * tu
    V = np.tile(_grid(size)[:, None], (1, size)) * tv
    if rotate:
        U, V = V, U
    if kind == "leather":
        pores = (_fbm(size, 40, 40, 2, rng) > 0.66).astype(np.float32)
        h = 0.55 * _fbm(size, 10, 10, 4, rng) + 0.45 * (1 - 0.9 * pores)
    elif kind == "brushed":
        h = _fbm(size, 2, 90, 3, rng)
    elif kind == "hammered":
        pts = rng.random((70, 2)).astype(np.float32)
        d = np.full((size, size), 9.0, np.float32)
        gx, gy = _grid(size)[None, :], _grid(size)[:, None]
        for px, py in pts:
            dx = np.abs(gx - px); dx = np.minimum(dx, 1 - dx)
            dy = np.abs(gy - py); dy = np.minimum(dy, 1 - dy)
            d = np.minimum(d, np.sqrt(dx * dx + dy * dy))
        h = np.clip(d / 0.085, 0, 1) ** 0.6 * 0.8 + 0.2 * _fbm(size, 20, 20, 3, rng)
    elif kind == "damascus":
        warp = 2.2 * _fbm(size, 3, 3, 4, rng) + 0.8 * _fbm(size, 9, 9, 3, rng)
        h = 0.5 + 0.5 * np.sin(2 * np.pi * (U * 6.0 + warp))
        h = 0.8 * h + 0.2 * _fbm(size, 4, 60, 3, rng)
    elif kind == "scales":
        rows, cols = 10.0, 7.0
        r = np.floor(V * rows)
        lx = (U * cols + 0.5 * (r % 2)) % 1.0 - 0.5
        ly = (V * rows) % 1.0
        d = np.sqrt(lx * lx + (ly - 0.15) ** 2 * 0.55)
        h = np.clip(1 - d / 0.62, 0, 1) ** 0.8
        h = 0.85 * h + 0.15 * _fbm(size, 12, 12, 2, rng)
    elif kind == "wood":
        warp = 2.5 * _fbm(size, 2, 5, 3, rng)
        ring = (V * 9.0 + warp) % 1.0
        h = 0.65 * ring + 0.35 * _fbm(size, 3, 70, 3, rng)
    elif kind == "stone":
        n = _fbm(size, 5, 5, 6, rng)
        crack = np.clip(1 - np.abs(_fbm(size, 4, 4, 3, rng) - 0.5) * 18, 0, 1)
        h = 0.8 * n - 0.35 * crack
    elif kind == "weave":
        cols, rows = 6.0, 6.0
        cx, cy = np.floor(U * cols), np.floor(V * rows)
        px, py = (U * cols) % 1.0, (V * rows) % 1.0
        hor = np.sqrt(np.sin(np.pi * py) + 1e-4) * (0.72 + 0.28 * np.sin(np.pi * px))
        ver = np.sqrt(np.sin(np.pi * px) + 1e-4) * (0.72 + 0.28 * np.sin(np.pi * py))
        h = np.where(((cx + cy) % 2) == 0, hor, ver) * (0.92 + 0.08 * _fbm(size, 16, 16, 2, rng))
    elif kind == "carbon":
        cols, rows = 10.0, 10.0
        cx, cy = np.floor(U * cols), np.floor(V * rows)
        px, py = (U * cols) % 1.0, (V * rows) % 1.0
        diag = ((cx + cy) // 2) % 2
        a = np.sin(np.pi * ((px + py * 0.5) % 1.0))
        b = np.sin(np.pi * ((py + px * 0.5) % 1.0))
        h = np.where(diag == 0, a, b)
    elif kind == "tread":
        chev = np.abs(((U * 14.0) % 1.0) - 0.5) * 2.0
        phase = (V * 3.0 + chev * 0.45) % 1.0
        groove = np.clip(np.abs(phase - 0.5) * 5.0, 0, 1)
        h = 0.25 + 0.75 * groove
        h = h * (0.94 + 0.06 * _fbm(size, 30, 30, 2, rng))
    elif kind == "panels":
        gx, gy = (U * 4.0) % 1.0, (V * 4.0) % 1.0
        line = np.minimum(np.minimum(gx, 1 - gx), np.minimum(gy, 1 - gy))
        h = np.clip(line * 55.0, 0, 1) * 0.5 + 0.5 - 0.06
        cxm, cym = (gx - 0.5), (gy - 0.5)
        for ox in (-0.4, 0.4):
            for oy in (-0.4, 0.4):
                rv = np.sqrt((cxm - ox) ** 2 + (cym - oy) ** 2)
                h += np.clip(1 - rv / 0.03, 0, 1) * 0.3
        h = h * (0.95 + 0.05 * _fbm(size, 20, 20, 2, rng))
    elif kind == "flake":
        h = rng.random((size, size)).astype(np.float32)
        h = 0.5 * h + 0.5 * _fbm(size, 120, 120, 1, rng)
    else:  # "bumps"
        h = _fbm(size, 8, 8, 5, rng)
    return _norm01(h.astype(np.float32))


def _put_image(name, arr, srgb):
    size = arr.shape[0]
    img = bpy.data.images.new(name, size, size, alpha=False)
    rgba = np.ones((size, size, 4), np.float32)
    rgba[..., :3] = np.clip(arr, 0, 1)
    img.pixels.foreach_set(rgba.ravel())
    img.colorspace_settings.name = "sRGB" if srgb else "Non-Color"
    try:
        img.pack()
    except Exception:
        pass
    return img


def make_pbr(name, kind="bumps", color=(0.5, 0.5, 0.5), color2=None, metallic=0.0, roughness=0.5,
             rough_var=0.3, normal_strength=2.0, tiles=(1, 1), size=256, seed=1, rotate=False,
             emission=None, emission_strength=2.0):
    """Material with generated colour, normal and roughness maps from one height field.
    kind: leather | brushed | hammered | damascus | scales | wood | stone | weave | carbon | tread | panels | flake | bumps.
    tiles=(u, v) repeats the pattern; rotate=True turns the pattern 90 degrees (stripes along the other axis).
    color alone = plain colour with normal + roughness relief; color + color2 = patterned colour map too.
    Needs UVs: every helper (cube, cylinder, cone, uv_sphere, torus, loft, sweep, prism) provides them."""
    existing = bpy.data.materials.get(name)
    if existing is not None:
        return existing
    try:
        if np is None:
            raise RuntimeError("numpy unavailable")
        size = int(min(max(size, 64), 1024))
        h = _height(kind, size, tiles, seed, rotate)
        c1 = np.array(color[:3], np.float32)
        c2 = np.array(color2[:3] if color2 is not None else [x * 0.5 for x in color[:3]], np.float32)
        t = (h ** 0.9)[..., None]
        albedo = c2 + (c1 - c2) * t
        albedo = albedo * (0.82 + 0.18 * h)[..., None]
        k = float(normal_strength) * size / 48.0
        dx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * 0.5 * k
        dy = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) * 0.5 * k
        nrm = np.stack([-dx, -dy, np.ones_like(h)], -1)
        nrm /= np.linalg.norm(nrm, axis=-1, keepdims=True)
        normal = nrm * 0.5 + 0.5
        rough = np.clip(roughness + rough_var * (0.5 - h), 0.04, 1.0)
        rough3 = np.repeat(rough[..., None], 3, -1)

        m = bpy.data.materials.new(name)
        m.diffuse_color = (float(color[0]), float(color[1]), float(color[2]), 1.0)
        m.use_nodes = True
        nt = m.node_tree
        bsdf = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED")
        bsdf.inputs["Metallic"].default_value = float(metallic)

        def tex(img, x, y):
            n = nt.nodes.new("ShaderNodeTexImage")
            n.image = img
            n.location = (x, y)
            return n

        # Plain colour stays a plain Base Color value (always right even if a texture fails to export);
        # an albedo map is only generated when a second colour asks for a pattern.
        bsdf.inputs["Base Color"].default_value = (float(color[0]), float(color[1]), float(color[2]), 1.0)
        if color2 is not None:
            t_alb = tex(_put_image(name + "_albedo", albedo, True), -700, 300)
            nt.links.new(t_alb.outputs["Color"], bsdf.inputs["Base Color"])
        t_rgh = tex(_put_image(name + "_rough", rough3, False), -700, 0)
        nt.links.new(t_rgh.outputs["Color"], bsdf.inputs["Roughness"])
        t_nrm = tex(_put_image(name + "_normal", normal, False), -1000, -300)
        nm = nt.nodes.new("ShaderNodeNormalMap")
        nm.inputs["Strength"].default_value = 1.0
        nt.links.new(t_nrm.outputs["Color"], nm.inputs["Color"])
        nt.links.new(nm.outputs["Normal"], bsdf.inputs["Normal"])
        if emission is not None:
            e = tuple(emission)
            bsdf.inputs["Emission Color"].default_value = (e[0], e[1], e[2], 1.0)
            bsdf.inputs["Emission Strength"].default_value = emission_strength
        return m
    except Exception as ex:
        print("[pbr] %s fell back to a plain material: %s" % (name, ex))
        try:
            m0 = bpy.data.materials.get(name)
            if m0 is not None:
                bpy.data.materials.remove(m0)
        except Exception:
            pass
        return make_mat(name, color, metallic=metallic, roughness=roughness, emission=emission,
                        emission_strength=emission_strength)

'''


def prepare_user_code(src):
    """Split the user's script into top-level statements so one failing statement does not
    stop the rest of the model. Returns ([(lineno, code), ...], dropped_helper_names).
    Any top-level def that re-implements a built-in helper is dropped: the tested pre-loaded
    version must win. Line numbers are kept so error messages stay right."""
    import ast
    tree = ast.parse(src)
    reserved = {
        n.name for n in ast.parse(PRELUDE_SRC).body
        if isinstance(n, ast.FunctionDef) and not n.name.startswith("_")
    }
    class _FixCalls(ast.NodeTransformer):
        """Vector(x, y, z) -> Vector((x, y, z)); Euler(a, b, c) -> Euler((a, b, c)); Quaternion(w, x, y, z) likewise.
        Valid forms such as Euler((a, b, c), 'XYZ') or Vector((x, y, z)) are left alone."""
        def visit_Call(self, node):
            self.generic_visit(node)
            if (isinstance(node.func, ast.Name) and not node.keywords
                    and not any(isinstance(a, ast.Starred) for a in node.args)):
                n = len(node.args)
                name = node.func.id
                is_str = lambda a: isinstance(a, ast.Constant) and isinstance(a.value, str)
                if name == "Vector" and n in (2, 3, 4):
                    node.args = [ast.Tuple(elts=node.args, ctx=ast.Load())]
                elif name == "Euler" and n == 3 and not any(is_str(a) for a in node.args):
                    node.args = [ast.Tuple(elts=node.args, ctx=ast.Load())]
                elif name == "Euler" and n == 4 and is_str(node.args[3]):
                    node.args = [ast.Tuple(elts=node.args[:3], ctx=ast.Load()), node.args[3]]
                elif name == "Quaternion" and n == 4 and not any(is_str(a) for a in node.args):
                    node.args = [ast.Tuple(elts=node.args, ctx=ast.Load())]
            return node
    tree = ast.fix_missing_locations(_FixCalls().visit(tree))
    steps, dropped = [], []
    for node in tree.body:
        if isinstance(node, ast.FunctionDef) and node.name in reserved:
            dropped.append(node.name)
            continue
        mod = ast.Module(body=[node], type_ignores=[])
        steps.append((node.lineno, compile(mod, "user_script.py", "exec")))
    return steps, dropped


def alias_missing_name(ex, ns):
    """A model often misspells a variable it defined itself (ECLL_X instead of CLL_X, wheel_radius instead
    of WheelRadius). Point the missing name at the closest defined name and let the statement run again."""
    import re
    import difflib
    m = re.search(r"name '([^']+)' is not defined", str(ex))
    if not m:
        return None
    missing = m.group(1)
    module_type = type(sys)
    names = [k for k, v in ns.items() if not k.startswith("__") and not isinstance(v, module_type)]
    lower = {}
    for k in names:
        lower.setdefault(k.lower().replace("_", ""), k)
    hit = lower.get(missing.lower().replace("_", ""))
    if hit is None:
        close = difflib.get_close_matches(missing, names, n=1, cutoff=0.85)
        hit = close[0] if close else None
    if hit is None or hit == missing:
        return None
    ns[missing] = ns[hit]
    return (missing, hit)


def describe_glb(path):
    """One log line that says what the exported GLB really contains (materials, textures), so a white or flat
    material can be traced to the export instead of guessed."""
    import json
    import struct
    with open(path, "rb") as f:
        data = f.read()
    n = struct.unpack("<I", data[12:16])[0]
    doc = json.loads(data[20:20 + n].decode("utf-8"))
    mats = doc.get("materials", [])
    parts = []
    for m in mats[:14]:
        pbr = m.get("pbrMetallicRoughness", {})
        fac = [round(x, 2) for x in pbr.get("baseColorFactor", [1, 1, 1, 1])[:3]]
        parts.append("%s(f=%s base=%s mr=%s n=%s)" % (
            str(m.get("name", "?"))[:18], fac,
            "tex" if "baseColorTexture" in pbr else "-",
            "tex" if "metallicRoughnessTexture" in pbr else "-",
            "tex" if "normalTexture" in m else "-"))
    return "[glb] %d materials, %d images, %d textures :: %s" % (
        len(mats), len(doc.get("images", [])), len(doc.get("textures", [])), "; ".join(parts))


def _here():
    try:
        return os.path.dirname(os.path.abspath(__file__))
    except NameError:
        argv = sys.argv
        if "--python" in argv:
            return os.path.dirname(os.path.abspath(argv[argv.index("--python") + 1]))
        raise


HERE = _here()
LOGS = []
RESULT = {"ok": False, "error": None, "logs": LOGS}


def log(msg):
    for line in str(msg).splitlines() or [""]:
        if len(LOGS) < 300:
            LOGS.append(line[:500])


class _Tee(io.TextIOBase):
    """Collect everything the user's script prints, and still pass it through."""

    def __init__(self, real):
        self.real = real

    def write(self, s):
        try:
            self.real.write(s)
        except Exception:
            pass
        for line in s.splitlines():
            if line.strip():
                log(line)
        return len(s)

    def flush(self):
        try:
            self.real.flush()
        except Exception:
            pass


def write_result(out_dir):
    RESULT["logs"] = LOGS
    tmp = os.path.join(out_dir, "result.json.tmp")
    final = os.path.join(out_dir, "result.json")
    with open(tmp, "w") as f:
        json.dump(RESULT, f)
    os.replace(tmp, final)


def adapt_source(src, out_dir):
    """Make desktop-Blender scripts run in this headless, Cycles-less build."""
    notes = []
    base = out_dir.replace("\\", "/")

    # Blend-relative paths: a string that starts with // (no .blend file is open).
    new = re.sub(r"([\"'])//(?!/)", lambda m: m.group(1) + base + "/", src)
    if new != src:
        notes.append("blend-relative '//' paths now point to the output folder")
        src = new

    # There is no window or screen in headless mode: bpy.context.screen is None.
    # Scripts only loop over its areas to aim the 3D viewport, which is irrelevant here.
    new = re.sub(r"bpy\.context\.screen\.areas", "[]", src)
    if new != src:
        notes.append("bpy.context.screen.areas replaced by an empty list (no viewport in headless mode)")
        src = new

    # Cycles is not part of this build.
    new = re.sub(r"(render\.engine\s*=\s*)([\"'])(CYCLES|BLENDER_EEVEE_NEXT)\2",
                 r"\1\2BLENDER_EEVEE\2", src)
    if new != src:
        notes.append("render engine set to BLENDER_EEVEE (Cycles is not available)")
        src = new

    out_lines, skipped = [], 0
    for line in src.split("\n"):
        stripped = line.strip()
        risky = (
            re.search(r"\.cycles\b", line)
            or re.search(r"addons\[[\"']cycles[\"']\]", line)
            or re.search(r"bpy\.ops\.render\.", line)
        )
        if (risky and stripped and not stripped.startswith("#")
                and not stripped.endswith(":") and not stripped.endswith(("(", "[", "{", ","))):
            indent = line[: len(line) - len(line.lstrip())]
            out_lines.append(indent + "pass  # [compat] skipped: " + stripped)
            skipped += 1
        else:
            out_lines.append(line)
    if skipped:
        notes.append("%d Cycles/render line(s) skipped" % skipped)
    return "\n".join(out_lines), notes


def mesh_objects(bpy):
    kinds = {"MESH", "CURVE", "SURFACE", "FONT", "META"}
    return [o for o in bpy.context.scene.objects if o.type in kinds]


def fix_materials(bpy):
    """A material colour set only through diffuse_color is invisible to the glTF
    exporter, which reads the Principled BSDF. Copy it across, and give objects
    with no material a default colour so models never come out white."""
    for mat in bpy.data.materials:
        try:
            dc = tuple(mat.diffuse_color)
            if not mat.use_nodes:
                mat.use_nodes = True
            nt = mat.node_tree
            bsdf = next((n for n in nt.nodes if n.type == "BSDF_PRINCIPLED"), None)
            if bsdf is None:
                continue
            sock = bsdf.inputs["Base Color"]
            if sock.is_linked:
                continue
            cur = tuple(sock.default_value)
            node_default = all(abs(cur[i] - 0.8) < 1e-3 for i in range(3))
            dc_default = all(abs(dc[i] - 0.8) < 1e-3 for i in range(3))
            if node_default and not dc_default:
                sock.default_value = (dc[0], dc[1], dc[2], dc[3])
        except Exception as ex:
            log("material fix skipped for %s: %s" % (mat.name, ex))

    default_mat = None
    for obj in mesh_objects(bpy):
        if obj.type == "MESH" and len(obj.data.materials) == 0:
            if default_mat is None:
                default_mat = bpy.data.materials.new("DefaultOrange")
                default_mat.use_nodes = True
                b = next(n for n in default_mat.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
                b.inputs["Base Color"].default_value = (0.96, 0.47, 0.13, 1.0)
            obj.data.materials.append(default_mat)


def world_bounds(bpy, objs):
    from mathutils import Vector

    deps = bpy.context.evaluated_depsgraph_get()
    lo = Vector((1e18, 1e18, 1e18))
    hi = Vector((-1e18, -1e18, -1e18))
    found = False
    for o in objs:
        ev = o.evaluated_get(deps)
        for corner in ev.bound_box:
            w = ev.matrix_world @ Vector(corner)
            for i in range(3):
                lo[i] = min(lo[i], w[i])
                hi[i] = max(hi[i], w[i])
            found = True
    return (lo, hi) if found else (None, None)


def count_geometry(bpy, objs):
    deps = bpy.context.evaluated_depsgraph_get()
    verts = faces = tris = 0
    for o in objs:
        ev = o.evaluated_get(deps)
        try:
            me = ev.to_mesh()
        except Exception:
            continue
        if me is None:
            continue
        me.calc_loop_triangles()
        verts += len(me.vertices)
        faces += len(me.polygons)
        tris += len(me.loop_triangles)
        ev.to_mesh_clear()
    return verts, faces, tris


def roblox_prep(bpy, objs, opts):
    roots = [o for o in objs if o.parent is None]
    target = opts.get("targetSize")
    if target:
        lo, hi = world_bounds(bpy, objs)
        if lo is not None:
            biggest = max(hi[i] - lo[i] for i in range(3))
            if biggest > 1e-9:
                f = float(target) / biggest
                for o in roots:
                    o.scale = (o.scale[0] * f, o.scale[1] * f, o.scale[2] * f)
                    o.location = (o.location[0] * f, o.location[1] * f, o.location[2] * f)
                bpy.context.view_layer.update()
                log("roblox prep: scaled by %.4f so the largest side is %s" % (f, target))
    if opts.get("placeOnGround", True):
        lo, hi = world_bounds(bpy, objs)
        if lo is not None:
            for o in roots:
                o.location = (o.location[0], o.location[1], o.location[2] - lo[2])
            bpy.context.view_layer.update()
            log("roblox prep: placed on the ground")
    max_tris = int(opts.get("maxTriangles") or 0)
    if max_tris > 0:
        _, _, tris = count_geometry(bpy, objs)
        if tris > max_tris:
            ratio = max(0.01, max_tris / float(tris))
            for o in objs:
                if o.type == "MESH":
                    mod = o.modifiers.new("RobloxDecimate", "DECIMATE")
                    mod.ratio = ratio
            bpy.context.view_layer.update()
            log("roblox prep: decimating %d -> about %d triangles (ratio %.3f)" % (tris, max_tris, ratio))


def main():
    t0 = time.time()
    job = json.load(open(os.path.join(HERE, "job.json")))
    out_dir = job.get("out_dir") or HERE
    os.makedirs(out_dir, exist_ok=True)
    os.chdir(out_dir)
    for stale in ("result.json", "model.glb"):
        try:
            os.remove(os.path.join(out_dir, stale))
        except OSError:
            pass
    before = set(os.listdir(out_dir))

    real_out, real_err = sys.stdout, sys.stderr
    script_error = None
    try:
        import bpy

        RESULT["blender"] = bpy.app.version_string
        bpy.ops.wm.read_factory_settings(use_empty=True)
        for attr, value in (("undo_steps", 0), ("use_global_undo", False)):
            try:
                setattr(bpy.context.preferences.edit, attr, value)
            except Exception as ex:
                log("[perf] could not set %s: %s" % (attr, ex))

        src = open(job["script_path"]).read()
        src, notes = adapt_source(src, out_dir)
        for n in notes:
            log("[compat] " + n)

        t_script = time.time()
        sys.stdout = _Tee(real_out)
        sys.stderr = _Tee(real_err)
        try:
            script_ns = {"__name__": "__main__"}
            try:
                exec(compile(PRELUDE_SRC, "bpy_prelude.py", "exec"), script_ns)
            except BaseException:
                log("[prelude] helper library failed to load: " + traceback.format_exc().splitlines()[-1])
            try:
                steps, dropped = prepare_user_code(src)
            except SyntaxError as se:
                raise RuntimeError("SyntaxError at line %s: %s | %s" % (
                    se.lineno, se.msg, (se.text or "").strip()[:120]))
            if dropped:
                log("[compat] used the built-in version of: " + ", ".join(dropped))
            step_errors = []
            for lineno, code in steps:
                for attempt in range(3):
                    try:
                        exec(code, script_ns)
                        break
                    except NameError as ex:
                        alias = alias_missing_name(ex, script_ns)
                        if alias is not None and attempt < 2:
                            log("[auto-fix] line %d: %s was not defined, used %s" % (lineno, alias[0], alias[1]))
                            continue
                        step_errors.append("line %d: %s: %s" % (lineno, type(ex).__name__, ex))
                        log("[skipped] line %d: %s: %s" % (lineno, type(ex).__name__, ex))
                        break
                    except Exception as ex:
                        step_errors.append("line %d: %s: %s" % (lineno, type(ex).__name__, ex))
                        log("[skipped] line %d: %s: %s" % (lineno, type(ex).__name__, ex))
                        break
            if step_errors:
                script_error = ("%d statement(s) failed and were skipped, the rest ran:\n" % len(step_errors)
                                + "\n".join(step_errors[:8]))
        except BaseException:
            script_error = traceback.format_exc().replace(HERE, "")
            log(script_error)
        finally:
            sys.stdout, sys.stderr = real_out, real_err
            RESULT["scriptMs"] = int((time.time() - t_script) * 1000)

        objs = mesh_objects(bpy)
        if not objs:
            if script_error:
                RESULT["error"] = script_error
                raise RuntimeError("The script failed before creating any mesh.")
            raise RuntimeError("The script finished but created no mesh objects.")

        fix_materials(bpy)
        opts = job.get("roblox") or {}
        if opts.get("enabled"):
            roblox_prep(bpy, objs, opts)

        t_export = time.time()
        glb = os.path.join(out_dir, "model.glb")
        try:
            # JPEG keeps the generated texture maps small inside the GLB
            bpy.ops.export_scene.gltf(
                filepath=glb,
                export_format="GLB",
                export_apply=True,
                export_materials="EXPORT",
                export_yup=True,
                use_selection=False,
                export_image_format="JPEG",
                export_jpeg_quality=85,
            )
        except TypeError:
            bpy.ops.export_scene.gltf(
                filepath=glb,
                export_format="GLB",
                export_apply=True,
                export_materials="EXPORT",
                export_yup=True,
                use_selection=False,
            )
        try:
            log(describe_glb(glb))
        except Exception as ex:
            log("[glb] could not inspect the export: %s" % ex)
        RESULT["exportMs"] = int((time.time() - t_export) * 1000)
        log("[perf] script %.1fs, GLB export %.1fs, %d objects" % (
            RESULT.get("scriptMs", 0) / 1000.0, RESULT["exportMs"] / 1000.0, len(objs)))
        verts, faces, tris = count_geometry(bpy, objs)
        RESULT.update(
            ok=True,
            glb=glb,
            objects=len(objs),
            vertexCount=verts,
            faceCount=faces,
            triangleCount=tris,
        )
        if script_error:
            last = [l for l in script_error.strip().splitlines() if l.strip()][-1]
            RESULT["partial"] = True
            RESULT["scriptError"] = script_error
            LOGS.insert(0, "WARNING: part of the script failed (%s). "
                           "Failing statements were skipped and everything else was built." % last[:200])
    except BaseException as ex:
        sys.stdout, sys.stderr = real_out, real_err
        RESULT["ok"] = False
        if not RESULT.get("error"):
            RESULT["error"] = "%s: %s\n%s" % (type(ex).__name__, ex, traceback.format_exc())
    finally:
        RESULT["durationMs"] = int((time.time() - t0) * 1000)
        try:
            extra = sorted(
                f for f in os.listdir(out_dir)
                if f not in before and f not in ("result.json", "result.json.tmp", "model.glb")
            )
            RESULT["extraFiles"] = extra
        except Exception:
            pass
        write_result(out_dir)
        try:
            sys.stdout.flush()
        except Exception:
            pass


main()
