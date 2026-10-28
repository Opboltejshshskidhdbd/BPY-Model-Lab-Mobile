import sys, os, io, json, time, traceback

t0 = time.time()
work_dir = os.path.dirname(os.path.abspath(__file__))
job_path = os.path.join(work_dir, "job.json")
with open(job_path, "r") as f:
    job = json.load(f)

script_path = job["script_path"]
out_dir = job["out_dir"]
roblox = job.get("roblox", {})
os.makedirs(out_dir, exist_ok=True)
glb_out = os.path.join(out_dir, "model.glb")
result_out = os.path.join(out_dir, "result.json")

logs = []
error_str = None
real_stdout = sys.stdout
real_stderr = sys.stderr
buf_out = io.StringIO()
buf_err = io.StringIO()

try:
    import bpy
    bpy.ops.wm.read_factory_settings(use_empty=True)

    sys.stdout = buf_out
    sys.stderr = buf_err
    globs = {"__file__": script_path, "__name__": "__main__"}
    with open(script_path, "r") as f:
        code = compile(f.read(), script_path, "exec")
        exec(code, globs)
    sys.stdout = real_stdout
    sys.stderr = real_stderr

    # Optional Roblox prep
    if roblox.get("enabled"):
        try:
            bpy.ops.object.select_all(action='SELECT')
            mesh_objs = [o for o in bpy.context.selected_objects if o.type == 'MESH']
            if mesh_objs and roblox.get("placeOnGround"):
                min_z = min((o.matrix_world @ v.co).z for o in mesh_objs for v in o.data.vertices) if mesh_objs else 0
                for o in mesh_objs:
                    o.location.z -= min_z
            max_tri = roblox.get("maxTriangles")
            if max_tri:
                total_tri = sum(len(o.data.polygons) * 2 for o in mesh_objs)
                if total_tri > max_tri:
                    ratio = max_tri / float(total_tri)
                    for o in mesh_objs:
                        mod = o.modifiers.new("RobloxDecimate", 'DECIMATE')
                        mod.ratio = max(0.05, min(1.0, ratio))
                        bpy.context.view_layer.objects.active = o
                        bpy.ops.object.modifier_apply(modifier=mod.name)
        except Exception as e:
            logs.append(f"[warn] roblox prep failed: {e}")

    # Export GLB
    bpy.ops.export_scene.gltf(
        filepath=glb_out,
        export_format='GLB',
        use_selection=False,
        export_apply=True
    )

    mesh_objs = [o for o in bpy.data.objects if o.type == 'MESH']
    verts = sum(len(o.data.vertices) for o in mesh_objs)
    faces = sum(len(o.data.polygons) for o in mesh_objs)
    tris = sum(len(o.data.loop_triangles) if hasattr(o.data, "loop_triangles") else len(o.data.polygons) * 2 for o in mesh_objs)
    obj_names = [o.name for o in bpy.data.objects]

    ok = True
except Exception as e:
    sys.stdout = real_stdout
    sys.stderr = real_stderr
    error_str = traceback.format_exc()
    ok = False
    verts = faces = tris = 0
    obj_names = []

for line in buf_out.getvalue().splitlines():
    if line.strip(): logs.append(f"[stdout] {line}")
for line in buf_err.getvalue().splitlines():
    if line.strip(): logs.append(f"[stderr] {line}")
if error_str:
    logs.append(error_str)

duration = int((time.time() - t0) * 1000)
blender_ver = ".".join(str(x) for x in bpy.app.version) if "bpy" in sys.modules else "unknown"

result = {
    "ok": ok,
    "error": error_str,
    "logs": logs,
    "blender": blender_ver,
    "glb": glb_out if ok and os.path.exists(glb_out) else None,
    "objects": obj_names,
    "vertexCount": verts,
    "faceCount": faces,
    "triangleCount": tris,
    "durationMs": duration
}
with open(result_out, "w") as f:
    json.dump(result, f, indent=2)
