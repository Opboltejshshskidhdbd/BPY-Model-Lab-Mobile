# BPy Model Lab engine wrapper.
# Run by headless Blender as:  blender -b --python engine_wrapper.py
# Reads job.json next to this file, runs the user's script, post-processes the
# scene, exports a GLB and ALWAYS writes result.json last (the app polls for it).
#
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
            exec(compile(src, "user_script.py", "exec"), {"__name__": "__main__"})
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
            LOGS.insert(0, "WARNING: the script stopped with an error (%s). "
                           "The model as it was at that moment was exported." % last[:200])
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
