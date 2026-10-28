"""
Engine wrapper script executed inside headless Blender on Android.
Loads the user's script, executes it, exports scene to GLB, and writes result.json.
"""
import bpy
import json
import os
import sys
import time
import traceback

def run():
    start_time = time.time()
    work_dir = os.environ.get("BPY_WORK_DIR", ".")
    user_script = os.path.join(work_dir, "user_script.py")
    result_file = os.path.join(work_dir, "result.json")
    out_glb = os.path.join(work_dir, "model.glb")
    log_file = os.path.join(work_dir, "engine.log")

    def log(msg):
        with open(log_file, "a") as f:
            f.write(f"[{time.strftime('%H:%M:%S')}] {msg}\n")
        print(f"[ENGINE] {msg}", flush=True)

    log("Starting Blender script execution...")

    # Reset Blender scene to empty
    try:
        bpy.ops.wm.read_factory_settings(use_empty=True)
    except Exception as e:
        log(f"Warning resetting factory: {e}")

    # Ensure at least a default collection exists
    if not bpy.data.collections:
        col = bpy.data.collections.new("Collection")
        bpy.context.scene.collection.children.link(col)

    # Capture stdout/stderr during execution
    import io
    stdout_capture = io.StringIO()
    stderr_capture = io.StringIO()
    old_stdout = sys.stdout
    old_stderr = sys.stderr

    exec_error = None
    try:
        sys.stdout = stdout_capture
        sys.stderr = stderr_capture
        with open(user_script, "r") as f:
            code = f.read()
        global_namespace = {
            "__name__": "__main__",
            "bpy": bpy,
        }
        exec(compile(code, user_script, "exec"), global_namespace)
    except Exception as e:
        exec_error = traceback.format_exc()
        log(f"Script error: {e}")
    finally:
        sys.stdout = old_stdout
        sys.stderr = old_stderr

    stdout_str = stdout_capture.getvalue()
    stderr_str = stderr_capture.getvalue()

    if exec_error:
        res = {
            "success": False,
            "error": exec_error,
            "stdout": stdout_str,
            "stderr": stderr_str,
            "execution_time_ms": int((time.time() - start_time) * 1000),
            "glb_path": None,
            "vertex_count": 0,
            "face_count": 0,
        }
        with open(result_file, "w") as f:
            json.dump(res, f, indent=2)
        log("Execution failed with error written to result.json")
        return

    # Count geometry
    total_verts = sum(len(m.vertices) for m in bpy.data.meshes)
    total_faces = sum(len(m.polygons) for m in bpy.data.meshes)
    log(f"Geometry: {len(bpy.data.meshes)} meshes, {total_verts} verts, {total_faces} faces")

    # Export to GLB
    try:
        bpy.ops.export_scene.gltf(
            filepath=out_glb,
            export_format='GLB',
            use_selection=False,
            export_apply=True,
            export_colors=True,
            export_materials='EXPORT',
        )
        log("GLB export complete")
    except Exception as e:
        log(f"GLB export failed: {e}")
        res = {
            "success": False,
            "error": f"GLB export failed: {traceback.format_exc()}",
            "stdout": stdout_str,
            "stderr": stderr_str,
            "execution_time_ms": int((time.time() - start_time) * 1000),
            "glb_path": None,
            "vertex_count": total_verts,
            "face_count": total_faces,
        }
        with open(result_file, "w") as f:
            json.dump(res, f, indent=2)
        return

    elapsed_ms = int((time.time() - start_time) * 1000)
    res = {
        "success": True,
        "error": None,
        "stdout": stdout_str,
        "stderr": stderr_str,
        "execution_time_ms": elapsed_ms,
        "glb_path": out_glb,
        "vertex_count": total_verts,
        "face_count": total_faces,
    }
    with open(result_file, "w") as f:
        json.dump(res, f, indent=2)
    log(f"Done in {elapsed_ms}ms")

if __name__ == "__main__":
    run()
