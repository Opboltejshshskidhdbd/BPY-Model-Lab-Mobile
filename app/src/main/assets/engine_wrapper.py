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
    Needs UVs: every helper (cube, cylinder, cone, uv_sphere, torus, loft) provides them."""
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




# ======================================================================================
# VERIFIED GENERATORS: complete, correctly proportioned models. The AI chooses parameters
# and then adds extra detail around the returned anchors. Z is up, ground is Z=0.
# ======================================================================================

def _m(given, name, color, **kw):
    return given if given is not None else make_mat(name, color, **kw)


def car(length=4.4, width=1.8, height=1.3, wheel_radius=0.34, style="sport", body=None,
        glass=None, chrome=None, tire=None, name="Car", loc=(0, 0, 0),
        stripes=None, spoiler=False, hood_scoop=False, flares=False, interior=True, spokes=5,
        splitter=False, diffuser=False, exhausts=2):
    """Complete car. Length along X (front = +X), width along Y, Z up, wheels on Z=0.
    style: sport | muscle | sedan | suv. body = paint material (make_mat).
    Options that are placed correctly for you: stripes (True for white, or a make_mat material: two racing stripes
    over hood, roof and trunk), spoiler, hood_scoop, flares (wheel-arch lips), interior (seats, dash, steering
    wheel visible through semi-transparent glass), spokes (spoke count of the wheels), splitter, diffuser,
    exhausts (2 or 4 tips).
    The returned dict has info["at"](u, v, w): world position on the car without guessing axes, where u runs from
    -1 (rear) to +1 (front), v from -1 (left) to +1 (right) and w from 0 (ground) to 1 (roof)."""
    L, W, H = float(length), float(width), float(height)
    r = float(wheel_radius)
    ox, oy, oz = loc
    P = lambda x, y, z: (x + ox, y + oy, z + oz)
    preset = {
        "sport": (0.45, 0.28, 0.66),
        "muscle": (0.50, 0.30, 0.68),
        "sedan": (0.50, 0.22, 0.74),
        "suv": (0.54, 0.16, 0.86),
    }.get(style, (0.47, 0.26, 0.68))
    belt_f, t0, t1 = preset
    c = max(0.12, r * 0.45)
    hb = max(belt_f * H, c + 0.34)
    if H < hb + 0.25:
        H = hb + 0.25

    paint = _m(body, name + "_Paint", (0.75, 0.05, 0.06), metallic=0.5, roughness=0.25)
    if glass is not None:
        glass_m = glass
    elif interior:
        glass_m = make_mat(name + "_Glass", (0.08, 0.12, 0.16), metallic=0.2, roughness=0.05, alpha=0.35)
    else:
        glass_m = make_mat(name + "_Glass", (0.05, 0.08, 0.12), metallic=0.3, roughness=0.05)
    chrome_m = _m(chrome, name + "_Chrome", (0.85, 0.87, 0.9), metallic=1.0, roughness=0.12)
    tire_m = tire if tire is not None else make_pbr(name + "_Tire", "tread", (0.10, 0.10, 0.10), (0.03, 0.03, 0.03),
                                                    roughness=0.9, rough_var=0.2, normal_strength=2.5, tiles=(3, 1))
    dark_m = make_mat(name + "_Dark", (0.02, 0.02, 0.025), roughness=0.6)
    lamp_m = make_mat(name + "_Headlamp", (1.0, 0.95, 0.8), emission=(1.0, 0.9, 0.6), emission_strength=3.0)
    tail_m = make_mat(name + "_Taillamp", (0.9, 0.02, 0.02), emission=(1.0, 0.0, 0.0), emission_strength=2.5)

    xs = lambda t: -L / 2 + t * L

    # --- lower body (one smooth closed solid, rear to front)
    ts = [0.0, 0.03, 0.10, 0.22, 0.50, 0.78, 0.92, 0.98, 1.0]
    wf = [0.82, 0.95, 1.0, 1.0, 1.0, 1.0, 0.97, 0.92, 0.80]
    zb = [c + 0.12, c + 0.04, c, c, c, c, c + 0.03, c + 0.08, c + 0.14]
    zt = [hb - 0.12, hb - 0.02, hb + 0.02, hb + 0.03, hb + 0.02, hb - 0.05, hb - 0.08, hb - 0.14, hb - 0.22]
    secs = [section((xs(t), 0, (b + tp) / 2), W * w, tp - b, axis="X", power=4, segments=20)
            for t, w, b, tp in zip(ts, wf, zb, zt)]
    loft(name + "_Body", [[Vector(p) + Vector(P(0, 0, 0)) for p in s] for s in secs], paint)

    # --- cabin (glass) and roof (paint)
    R = H - hb
    cab = [(t0, 0.74, 0.12), (t0 + 0.07, 0.68, 0.80), (t0 + 0.16, 0.64, 1.0),
           (t1 - 0.10, 0.64, 1.0), (t1 - 0.03, 0.70, 0.55), (t1, 0.74, 0.10)]
    csecs = []
    for t, w, f in cab:
        top = hb + f * R
        bot = hb - 0.04
        csecs.append(section((xs(t), 0, (bot + top) / 2), W * w, top - bot, axis="X", power=3, segments=16))
    loft(name + "_Cabin", [[Vector(p) + Vector(P(0, 0, 0)) for p in s] for s in csecs], glass_m)
    rsecs = []
    for t, w, f in cab[1:5]:
        top = hb + f * R + 0.012
        rsecs.append(section((xs(t), 0, top - 0.02), W * w * 0.94, 0.04, axis="X", power=3, segments=16))
    loft(name + "_Roof", [[Vector(p) + Vector(P(0, 0, 0)) for p in s] for s in rsecs], paint)

    # --- underbody filler
    cube(name + "_Underbody", P(0, 0, c + 0.05), (L * 0.80, W * 0.80, 0.08), dark_m)

    # --- wheels
    tw = max(0.18, r * 0.62)
    yc = W / 2 - tw / 2 - 0.005
    fx, rx = 0.30 * L, -0.29 * L
    wheels = []
    for ax_name, wx in (("F", fx), ("R", rx)):
        for sy in (-1, 1):
            side = "L" if sy < 0 else "R"
            tag = "%s_%s%s" % (name, ax_name, side)
            cylinder(tag + "_Arch", P(wx, sy * (yc - 0.006), r + 0.05), radius=r + 0.05, depth=tw + 0.03,
                     vertices=28, mat=dark_m, rot=(pi / 2, 0, 0))
            cylinder(tag + "_Tire", P(wx, sy * yc, r), radius=r, depth=tw, vertices=28, mat=tire_m,
                     rot=(pi / 2, 0, 0))
            cylinder(tag + "_Rim", P(wx, sy * yc, r), radius=r * 0.66, depth=tw + 0.02, vertices=28,
                     mat=chrome_m, rot=(pi / 2, 0, 0))
            yf = sy * (yc + (tw + 0.02) / 2 + 0.004)
            cylinder(tag + "_Hub", P(wx, yf, r), radius=r * 0.2, depth=0.03, vertices=16, mat=dark_m,
                     rot=(pi / 2, 0, 0))
            for k in range(max(3, int(spokes))):
                a = tau * k / max(3, int(spokes)) + 0.3
                beam("%s_Spoke%d" % (tag, k), P(wx, yf, r),
                     P(wx + cos(a) * r * 0.6, yf, r + sin(a) * r * 0.6), 0.035, 0.02, dark_m)
            wheels.append((wx, sy * yc, r))
            if flares:
                torus(tag + "_Flare", P(wx, sy * (W / 2 + 0.004), r), major_radius=r + 0.075, minor_radius=0.045,
                      mat=paint, rot=(pi / 2, 0, 0))

    # --- lights, bumpers, grille
    for sy in (-1, 1):
        s = "L" if sy < 0 else "R"
        uv_sphere("%s_Headlight%s" % (name, s), P(L / 2 - 0.14, sy * 0.30 * W, hb - 0.13), radius=0.085,
                  mat=lamp_m, scale=(0.7, 1.3, 0.8))
        cube("%s_Taillight%s" % (name, s), P(-L / 2 + 0.03, sy * 0.33 * W, hb - 0.10), (0.05, 0.30, 0.07), tail_m)
    cube(name + "_FrontBumper", P(L / 2 - 0.015, 0, c + 0.10), (0.07, W * 0.84, 0.09), chrome_m, bevel=0.01)
    cube(name + "_RearBumper", P(-L / 2 + 0.015, 0, c + 0.10), (0.07, W * 0.84, 0.09), chrome_m, bevel=0.01)
    cube(name + "_Grille", P(L / 2 - 0.005, 0, hb - 0.20), (0.03, W * 0.40, 0.07), dark_m)

    # --- exhaust tips, splitter, diffuser
    ex_y = [0.30] if int(exhausts) <= 1 else ([0.26, 0.34] if int(exhausts) == 2 else [0.18, 0.28, 0.38])
    if int(exhausts) == 2:
        ex_y = [0.30]
    for yy in ex_y:
        for sy in (-1, 1):
            limb("%s_Exhaust%s%s" % (name, "L" if sy < 0 else "R", int(yy * 100)),
                 P(-L / 2 + 0.05, sy * yy * W, c + 0.10), P(-L / 2 - 0.08, sy * yy * W, c + 0.10), 0.04, 0.04, chrome_m)
    if splitter:
        cube(name + "_Splitter", P(L / 2 - 0.10, 0, c + 0.03), (0.34, W * 0.90, 0.035), dark_m, bevel=0.01)
    if diffuser:
        cube(name + "_Diffuser", P(-L / 2 + 0.12, 0, c + 0.06), (0.36, W * 0.62, 0.06), dark_m, bevel=0.01)
        for k in range(5):
            cube("%s_DiffuserFin%d" % (name, k), P(-L / 2 + 0.10, (k - 2) * W * 0.12, c + 0.14), (0.30, 0.015, 0.14), dark_m)

    # --- doors, handles, mirrors
    xa, xb = xs(t0 + 0.08), xs(t1 - 0.08)
    for sy in (-1, 1):
        s = "L" if sy < 0 else "R"
        ym = sy * (W / 2 + 0.002)
        zline = (c + 0.10 + hb - 0.06) / 2
        for k, xl in enumerate((xa, xb)):
            cube("%s_DoorLine%s%d" % (name, s, k), P(xl, ym, zline), (0.012, 0.012, hb - c - 0.18), dark_m)
        cube("%s_Handle%s" % (name, s), P(xs(t0 + 0.30 * (t1 - t0)), sy * (W / 2 + 0.006), hb - 0.07),
             (0.14, 0.02, 0.025), chrome_m)
        xm = xs(t1 - 0.04)
        beam("%s_MirrorArm%s" % (name, s), P(xm, sy * 0.34 * W, hb + 0.05), P(xm, sy * (0.35 * W + 0.10), hb + 0.07),
             0.025, 0.02, dark_m)
        cube("%s_Mirror%s" % (name, s), P(xm, sy * (0.35 * W + 0.13), hb + 0.07), (0.08, 0.14, 0.10), paint, bevel=0.01)


    # --- interior visible through the glass
    if interior:
        seat_m = make_pbr(name + "_Seat", "leather", (0.12, 0.10, 0.10), (0.03, 0.02, 0.02),
                          roughness=0.55, rough_var=0.25, normal_strength=1.5, tiles=(2, 2))
        xseat = xs(t0 + 0.40 * (t1 - t0))
        for sy in (-1, 1):
            s = "L" if sy < 0 else "R"
            cube("%s_SeatBase%s" % (name, s), P(xseat, sy * 0.22 * W, c + 0.30), (0.48, 0.42, 0.12), seat_m, bevel=0.02)
            cube("%s_SeatBack%s" % (name, s), P(xseat - 0.22, sy * 0.22 * W, c + 0.58), (0.10, 0.42, 0.55), seat_m, bevel=0.02)
            cube("%s_Headrest%s" % (name, s), P(xseat - 0.22, sy * 0.22 * W, c + 0.92), (0.09, 0.22, 0.14), seat_m, bevel=0.02)
        cube(name + "_Dash", P(xs(t1 - 0.07), 0, hb + 0.0), (0.14, W * 0.62, 0.20), seat_m, bevel=0.02)
        torus(name + "_SteeringWheel", P(xs(t1 - 0.17), -0.22 * W, hb + 0.04), major_radius=0.17, minor_radius=0.02,
              mat=dark_m, rot=(0, pi / 2 * 0.75, 0))
        cube(name + "_Console", P(xseat, 0, c + 0.34), (0.55, 0.14, 0.16), dark_m, bevel=0.02)

    # --- racing stripes (hood, roof, trunk)
    if stripes:
        stripe_m = stripes if stripes is not True else make_mat(name + "_Stripe", (0.95, 0.95, 0.95), roughness=0.3)
        roof_z = hb + R + 0.022
        for sy in (-1, 1):
            y = sy * 0.12
            s = "L" if sy < 0 else "R"
            pts_hood = [(xs(t1 - 0.02), hb - 0.045), (xs(0.84), hb - 0.065), (xs(0.92), hb - 0.075), (xs(0.965), hb - 0.125)]
            for k in range(len(pts_hood) - 1):
                (xa_, za_), (xb_, zb_) = pts_hood[k], pts_hood[k + 1]
                beam("%s_StripeHood%s%d" % (name, s, k), P(xa_, y, za_ + 0.012), P(xb_, y, zb_ + 0.012), 0.012, 0.13, stripe_m)
            beam("%s_StripeRoof%s" % (name, s), P(xs(t0 + 0.16), y, roof_z), P(xs(t1 - 0.10), y, roof_z), 0.012, 0.13, stripe_m)
            pts_trunk = [(xs(0.05), hb - 0.015), (xs(0.10), hb + 0.025), (xs(0.22), hb + 0.04), (xs(t0), hb + 0.04)]
            for k in range(len(pts_trunk) - 1):
                (xa_, za_), (xb_, zb_) = pts_trunk[k], pts_trunk[k + 1]
                beam("%s_StripeTrunk%s%d" % (name, s, k), P(xa_, y, za_ + 0.012), P(xb_, y, zb_ + 0.012), 0.012, 0.13, stripe_m)

    # --- spoiler and hood scoop
    if spoiler:
        xsp = -L / 2 + 0.22
        for sy in (-1, 1):
            limb("%s_SpoilerPost%s" % (name, "L" if sy < 0 else "R"), P(xsp, sy * 0.30 * W, hb - 0.01),
                 P(xsp, sy * 0.30 * W, hb + 0.22), 0.025, 0.025, dark_m)
        cube(name + "_SpoilerWing", P(xsp, 0, hb + 0.24), (0.30, W * 0.80, 0.035), paint, bevel=0.01)
    if hood_scoop:
        xsc = xs(0.82)
        cube(name + "_Scoop", P(xsc, 0, hb - 0.02), (0.55, 0.36, 0.10), paint, bevel=0.015)
        cube(name + "_ScoopIntake", P(xsc + 0.28, 0, hb - 0.02), (0.03, 0.28, 0.07), dark_m)

    def _at(u, v, w):
        return (ox + u * L / 2, oy + v * W / 2, oz + w * H)

    return {
        "at": _at, "forward_axis": "+X", "up_axis": "+Z",
        "length": L, "width": W, "height": H, "belt_z": hb, "roof_z": H, "ground_clearance": c,
        "front_x": L / 2, "rear_x": -L / 2, "hood_x": (xs(t1), L / 2), "trunk_x": (-L / 2, xs(t0)),
        "wheel_centers": wheels, "paint": paint, "chrome": chrome_m, "dark": dark_m,
    }


def sword(style="knight", blade_length=None, blade_width=None, thickness=None, guard_width=None,
          grip_length=None, curve=None, blade=None, guard=None, grip=None, fuller=None,
          name="Sword", loc=(0, 0, 0), glow=None, gem=None, scabbard=None):
    """Complete sword standing on Z (pommel at bottom, tip up). style: knight | katana | greatsword | scimitar.
    Any size argument overrides the style preset. Materials come from make_mat (blade, guard, grip, fuller).
    glow=(r, g, b) makes the fuller a glowing inlay; gem=(r, g, b) sets glowing gems on the pommel and guard;
    scabbard=True (or a make_mat material) adds a matching scabbard standing beside the sword.
    The returned dict has info["along"](t): point on the sword centre line, t=0 pommel .. t=1 tip."""
    presets = {
        "knight": (0.95, 0.08, 0.022, 0.26, 0.22, 0.0, "bar"),
        "katana": (0.72, 0.034, 0.009, 0.08, 0.26, 0.05, "disc"),
        "greatsword": (1.4, 0.13, 0.03, 0.42, 0.38, 0.0, "bar"),
        "scimitar": (0.8, 0.07, 0.016, 0.20, 0.18, 0.12, "bar"),
    }
    bl0, bw0, th0, gw0, gl0, cv0, gstyle = presets.get(style, presets["knight"])
    BL = blade_length if blade_length is not None else bl0
    BW = blade_width if blade_width is not None else bw0
    TH = thickness if thickness is not None else th0
    GW = guard_width if guard_width is not None else gw0
    GL = grip_length if grip_length is not None else gl0
    CV = curve if curve is not None else cv0
    ox, oy, oz = loc
    P = lambda x, y, z: (x + ox, y + oy, z + oz)

    steel = blade if blade is not None else make_pbr(name + "_Steel", "damascus", (0.80, 0.82, 0.86), (0.38, 0.40, 0.45),
                                                     metallic=1.0, roughness=0.28, rough_var=0.35, normal_strength=0.8)
    metal = guard if guard is not None else make_pbr(name + "_Guard", "hammered", (0.72, 0.52, 0.22), (0.30, 0.20, 0.07),
                                                     metallic=0.9, roughness=0.38, rough_var=0.3, normal_strength=1.5)
    grip_textured = grip is None
    leather = grip if grip is not None else make_pbr(name + "_Grip", "weave", (0.50, 0.07, 0.07), (0.10, 0.015, 0.015),
                                                     roughness=0.8, rough_var=0.2, normal_strength=2.5, tiles=(2, 3))
    if fuller is not None:
        groove = fuller
    elif glow is not None:
        groove = make_mat(name + "_Fuller", glow, roughness=0.2, emission=glow, emission_strength=4.0)
    else:
        groove = make_mat(name + "_Fuller", (0.33, 0.35, 0.40), metallic=0.9, roughness=0.5)
    gem_m = make_mat(name + "_Gem", gem, roughness=0.1, emission=gem, emission_strength=2.5) if gem is not None else None
    wrap = make_mat(name + "_Wrap", (0.08, 0.05, 0.03), roughness=0.95)

    pr = max(0.035, GL * 0.2)
    uv_sphere(name + "_Pommel", P(0, 0, pr), radius=pr, mat=metal, scale=(1, 1, 0.9))
    if gem_m is not None:
        uv_sphere(name + "_PommelGem", P(0, pr * 0.78, pr), radius=pr * 0.38, mat=gem_m)
        uv_sphere(name + "_PommelGemB", P(0, -pr * 0.78, pr), radius=pr * 0.38, mat=gem_m)
    z0 = pr * 1.7
    z1 = z0 + GL
    gt = 0.03
    zg = z1 + gt / 2
    zb = z1 + gt
    gr = max(0.016, TH * 0.9 + 0.008) if style != "greatsword" else 0.024

    # grip: smooth solid + wraps
    radii = [gr, gr * 1.15, gr, gr * 1.15, gr * 0.95, gr * 1.05]
    gs = [section((0, 0, z0 + GL * i / (len(radii) - 1)), 2 * rr, 2 * rr, axis="Z", power=2, segments=14)
          for i, rr in enumerate(radii)]
    loft(name + "_Grip", [[Vector(p) + Vector(P(0, 0, 0)) for p in s] for s in gs], leather)
    nwr = 0 if grip_textured else 7
    for i in range(nwr):
        torus("%s_Wrap%d" % (name, i), P(0, 0, z0 + GL * (i + 0.5) / nwr), major_radius=gr * 1.13,
              minor_radius=0.0045, mat=wrap)

    # guard
    if gstyle == "disc":
        cylinder(name + "_Tsuba", P(0, 0, zg), radius=GW / 2 + 0.01, depth=0.008, vertices=32, mat=metal)
        cylinder(name + "_Habaki", P(0, 0, zb + 0.015), radius=BW * 0.62, depth=0.04, vertices=20, mat=metal,
                 scale=(1, 0.4, 1))
    else:
        beam(name + "_Crossguard", P(-GW / 2, 0, zg), P(GW / 2, 0, zg), 0.03, 0.04, metal)
        uv_sphere(name + "_GuardBoss", P(0, 0, zg), radius=0.03, mat=gem_m if gem_m is not None else metal)
        for sx in (-1, 1):
            tag = "L" if sx < 0 else "R"
            uv_sphere("%s_Finial%s" % (name, tag), P(sx * GW / 2, 0, zg), radius=0.022, mat=metal)
            cone("%s_Quillon%s" % (name, tag), P(sx * GW / 2, 0, zg + 0.045), radius1=0.016, radius2=0.0,
                 depth=0.07, vertices=12, mat=metal)

    # blade: one tapered lens-section solid, optionally curved
    N = 14

    def taper(t, floor):
        return 1.0 if t < 0.85 else max(floor, ((1 - t) / 0.15) ** 0.5)

    def wt(t):
        return BW * (1 - 0.28 * t) * taper(t, 0.04)

    def tt(t):
        return TH * (1 - 0.45 * t) * taper(t, 0.15)

    def xc(t):
        return CV * t * t

    bs = [section((xc(i / (N - 1)), 0, zb + BL * i / (N - 1)), wt(i / (N - 1)), tt(i / (N - 1)),
                  axis="Z", power=1.5, segments=12) for i in range(N)]
    loft(name + "_Blade", [[Vector(p) + Vector(P(0, 0, 0)) for p in s] for s in bs], steel)

    # fuller: raised inlay on both faces
    nseg = 6
    for sy in (-1, 1):
        tag = "A" if sy < 0 else "B"
        for k in range(nseg):
            ta = 0.05 + 0.67 * k / nseg
            tb = 0.05 + 0.67 * (k + 1) / nseg
            pa = P(xc(ta), sy * (tt(ta) / 2 - 0.0006), zb + BL * ta)
            pb = P(xc(tb), sy * (tt(tb) / 2 - 0.0006), zb + BL * tb)
            beam("%s_Fuller%s%d" % (name, tag, k), pa, pb, max(0.006, BW * 0.18), 0.004, groove)


    # scabbard standing next to the sword (own object group, same height)
    if scabbard:
        sc_m = scabbard if scabbard is not True else make_mat(name + "_Scabbard", (0.12, 0.07, 0.05), roughness=0.75)
        xo = GW / 2 + BW + 0.05
        sl = BL * 1.03
        ss = []
        for i in range(10):
            t = i / 9.0
            taper = 1.0 if t < 0.85 else max(0.25, 1.0 - (t - 0.85) / 0.15 * 0.75)
            ss.append(section((xo + CV * t * t, 0, zb - 0.02 + sl * t), BW * 1.30 * taper, TH * 2.8 * taper,
                              axis="Z", power=1.8, segments=12))
        loft(name + "_ScabbardBody", [[Vector(p) + Vector(P(0, 0, 0)) for p in s_] for s_ in ss], sc_m)
        cone(name + "_Chape", P(xo + CV, 0, zb - 0.02 + sl + 0.012), radius1=BW * 0.2, radius2=BW * 0.55, depth=0.04,
             vertices=12, mat=metal)
        cylinder(name + "_Throat", P(xo, 0, zb - 0.005), radius=BW * 0.75, depth=0.035, vertices=16, mat=metal,
                 scale=(1, 0.5, 1))
        for k, tb in enumerate((0.35, 0.7)):
            cylinder("%s_Band%d" % (name, k), P(xo + CV * tb * tb, 0, zb - 0.02 + sl * tb), radius=BW * 0.74, depth=0.02,
                     vertices=16, mat=metal, scale=(1, 0.5, 1))

    total = zb + BL

    def _along(t):
        z = t * total
        tb = max(0.0, (z - zb) / BL) if BL > 0 else 0.0
        return (ox + CV * tb * tb, oy, oz + z)

    tip_t = 1.0
    return {
        "along": _along,
        "pommel_z": pr, "grip_z": (z0, z1), "guard_z": zg, "blade_base_z": zb, "tip": (xc(tip_t), 0, zb + BL),
        "blade_length": BL, "blade_width": BW, "total_length": zb + BL, "steel": steel, "metal": metal,
        "leather": leather,
    }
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
