import bpy
import math
import random
from mathutils import Vector

# ============================================================
# GALAXY AXE V3 — COSMIC EXECUTIONER (TRUE AXE FEEL)
# Blender 5.3 | Procedural Celestial Weapon
# ============================================================

random.seed(99)

PREFIX = "GALAXY_AXE"
COLLECTION_NAME = "GALAXY_AXE_COLLECTION"

# ---------------- CLEANUP ----------------
for obj in list(bpy.data.objects):
    bpy.data.objects.remove(obj, do_unlink=True)

for col in list(bpy.data.collections):
    if col.name == COLLECTION_NAME:
        bpy.data.collections.remove(col)

scene = bpy.context.scene
COL = bpy.data.collections.new(COLLECTION_NAME)
scene.collection.children.link(COL)

def move_to_collection(obj):
    for old_col in list(obj.users_collection):
        old_col.objects.unlink(obj)
    COL.objects.link(obj)
    return obj

# ---------------- MATERIALS ----------------
def make_mat(name, color, metallic=0.0, roughness=0.4, emission_color=None, emission_strength=0.0):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*color, 1.0)
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    if bsdf:
        bsdf.inputs["Base Color"].default_value = (*color, 1.0)
        bsdf.inputs["Metallic"].default_value = metallic
        bsdf.inputs["Roughness"].default_value = roughness
        if emission_color is not None:
            if "Emission Color" in bsdf.inputs:
                bsdf.inputs["Emission Color"].default_value = (*emission_color, 1.0)
            elif "Emission" in bsdf.inputs:
                bsdf.inputs["Emission"].default_value = (*emission_color, 1.0)
            if "Emission Strength" in bsdf.inputs:
                bsdf.inputs["Emission Strength"].default_value = emission_strength
    return mat

MAT = {
    "void_metal": make_mat("Void Metal", (0.03, 0.03, 0.05), 0.85, 0.3),
    "dark_matter": make_mat("Dark Matter", (0.1, 0.02, 0.2), 0.7, 0.4),
    "cyan_edge": make_mat("Cyan Energy", (0.0, 0.9, 1.0), 0.0, 0.1, (0.0, 0.9, 1.0), 4.0),
    "purple_core": make_mat("Purple Core", (0.5, 0.0, 1.0), 0.1, 0.2, (0.5, 0.0, 1.0), 6.0),
    "starlight": make_mat("Starlight", (1.0, 1.0, 1.0), 0.0, 0.0, (1.0, 1.0, 1.0), 8.0),
    "gold": make_mat("Cosmic Gold", (0.8, 0.5, 0.1), 0.8, 0.3),
    "space_rock": make_mat("Space Rock", (0.08, 0.08, 0.1), 0.2, 0.9)
}

# ---------------- GEOMETRY HELPERS ----------------
def cube(name, loc, size, mat, bevel=0.0, rotation=None):
    bpy.ops.mesh.primitive_cube_add(size=1, location=loc)
    obj = bpy.context.object
    obj.name = name
    obj.dimensions = size
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    if rotation is not None:
        obj.rotation_euler = rotation
    if mat:
        obj.data.materials.append(mat)
    if bevel > 0:
        mod = obj.modifiers.new("Bevel", "BEVEL")
        mod.width = bevel
        mod.segments = 1
        normal = obj.modifiers.new("Weighted Normals", "WEIGHTED_NORMAL")
        normal.keep_sharp = True
    return move_to_collection(obj)

def ico(name, loc, scale, mat, subdivisions=1):
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=subdivisions, radius=1, location=loc)
    obj = bpy.context.object
    obj.name = name
    obj.scale = scale
    if mat:
        obj.data.materials.append(mat)
    return move_to_collection(obj)

def beam(name, start, end, width, depth, mat, bevel=0.0):
    start = Vector(start)
    end = Vector(end)
    delta = end - start
    obj = cube(name, (start + end) / 2, (width, depth, delta.length), mat, bevel=bevel)
    obj.rotation_mode = "QUATERNION"
    obj.rotation_quaternion = delta.to_track_quat("Z", "Y")
    return obj

# ============================================================
# 1. RUGGED HANDLE
# ============================================================
# Main Handle
bpy.ops.mesh.primitive_cylinder_add(vertices=8, radius=0.22, depth=6.0, location=(0, 0, 3.0))
handle = bpy.context.object
handle.name = "Axe | Main Handle"
handle.data.materials.append(MAT["void_metal"])
move_to_collection(handle)

# Heavy Leather/Metal Wraps
for i in range(14):
    z = 0.5 + i * 0.35
    cyl = bpy.ops.mesh.primitive_cylinder_add(vertices=8, radius=0.26, depth=0.12, location=(0, 0, z))
    wrap = bpy.context.object
    wrap.name = "Axe | Handle Wrap"
    wrap.data.materials.append(MAT["dark_matter"] if i % 2 == 0 else MAT["gold"])
    move_to_collection(wrap)

# Heavy Spiked Pommel
ico("Axe | Pommel Core", (0, 0, 0.0), (0.35, 0.35, 0.35), MAT["void_metal"], 1)
beam("Axe | Pommel Spike", (0, 0, 0.1), (0, 0, -0.6), 0.25, 0.25, MAT["cyan_edge"])

# ============================================================
# 2. THE HEAVY AXE HEAD (Central Hub)
# ============================================================
HEAD_Z = 5.8
# Thick, bulky central block where blades connect
cube("Axe | Head Hub", (0, 0, HEAD_Z), (1.2, 0.6, 1.8), MAT["void_metal"], bevel=0.05)
cube("Axe | Hub Trim Top", (0, 0, HEAD_Z + 0.9), (1.0, 0.7, 0.2), MAT["gold"], bevel=0.02)
cube("Axe | Hub Trim Bot", (0, 0, HEAD_Z - 0.9), (1.0, 0.7, 0.2), MAT["gold"], bevel=0.02)

# Glowing Core inside the hub
ico("Axe | Cosmic Core", (0, 0, HEAD_Z), (0.45, 0.3, 0.6), MAT["purple_core"], 2)

# ============================================================
# 3. MASSIVE CRESCENT BLADE (Right Side)
# ============================================================
# Generating a curved blade using multiple segments to get the "Axe" shape
blade_points = []
# (x, z) coordinates for the curved cutting edge
curve = [
    (0.6, 1.0),   # Top inner
    (1.8, 1.4),
    (3.0, 0.8),
    (3.6, 0.0),   # Point
    (3.0, -0.8),
    (1.8, -1.4),
    (0.6, -1.0)   # Bottom inner
]

# Build the dark metal body of the blade
for i in range(len(curve) - 1):
    p1 = (curve[i][0], 0, HEAD_Z + curve[i][1])
    p2 = (curve[i+1][0], 0, HEAD_Z + curve[i+1][1])
    
    # Main blade thickness
    beam("Axe | Blade Body", p1, p2, 0.4, 0.25, MAT["dark_matter"])
    
    # Glowing Sharp Edge (Offset slightly outward)
    edge_offset = 0.25
    angle = math.atan2(curve[i+1][1] - curve[i][1], curve[i+1][0] - curve[i][0])
    ox = math.sin(angle) * edge_offset
    oz = -math.cos(angle) * edge_offset
    
    e1 = (p1[0] + ox, 0, p1[2] + oz)
    e2 = (p2[0] + ox, 0, p2[2] + oz)
    beam("Axe | Blade Edge", e1, e2, 0.05, 0.2, MAT["cyan_edge"])

# Fill the inner gap between the hub and the blade
beam("Axe | Blade Neck Top", (0.4, 0, HEAD_Z + 0.8), (1.2, 0, HEAD_Z + 1.2), 0.4, 0.3, MAT["void_metal"])
beam("Axe | Blade Neck Bot", (0.4, 0, HEAD_Z - 0.8), (1.2, 0, HEAD_Z - 1.2), 0.4, 0.3, MAT["void_metal"])

# Cosmic Energy running through the blade
beam("Axe | Energy Vein", (0.6, -0.15, HEAD_Z + 0.5), (3.2, -0.15, HEAD_Z + 0.1), 0.1, 0.05, MAT["starlight"])


# ============================================================
# 4. BACK SPIKE / HAMMER (Left Side)
# ============================================================
# Heavy, jagged counter-balance
beam("Axe | Back Spike Base", (-0.5, 0, HEAD_Z), (-1.5, 0, HEAD_Z + 0.5), 0.6, 0.4, MAT["void_metal"])
beam("Axe | Back Spike Tip", (-1.5, 0, HEAD_Z + 0.5), (-2.8, 0, HEAD_Z + 0.8), 0.2, 0.2, MAT["cyan_edge"])

beam("Axe | Back Spike Lower", (-0.5, 0, HEAD_Z), (-1.2, 0, HEAD_Z - 0.8), 0.5, 0.4, MAT["void_metal"])
beam("Axe | Back Spike Lower Tip", (-1.2, 0, HEAD_Z - 0.8), (-2.2, 0, HEAD_Z - 1.2), 0.15, 0.15, MAT["cyan_edge"])

# ============================================================
# 5. COSMIC SHARDS & ORBITING RINGS
# ============================================================
# Floating shattered pieces around the blade
for i in range(12):
    # Bias towards the right side where the blade is
    x_offset = random.uniform(1.5, 4.0) * random.choice([1, 1, 1, -1])
    z_offset = random.uniform(-2.0, 2.0)
    y_offset = random.uniform(-0.5, 0.5)
    size = random.uniform(0.1, 0.35)
    
    shard = cube("Axe | Shatter", (x_offset, y_offset, HEAD_Z + z_offset), 
                 (size, size*0.3, size*1.5), 
                 MAT["space_rock"] if i%2==0 else MAT["purple_core"], bevel=0.02)
    shard.rotation_euler = (random.uniform(0, 3), random.uniform(0, 3), random.uniform(0, 3))

# Energy Rings orbiting around the HEAD (not the handle)
bpy.ops.object.empty_add(location=(0, 0, HEAD_Z))
pivot = bpy.context.object
pivot.rotation_euler = (math.radians(20), math.radians(-30), 0)
move_to_collection(pivot)

for i in range(40):
    a1 = math.tau * i / 40
    a2 = math.tau * (i+1) / 40
    p1 = (math.cos(a1) * 2.8, math.sin(a1) * 2.8, 0)
    p2 = (math.cos(a2) * 2.8, math.sin(a2) * 2.8, 0)
    
    ring_seg = beam("Axe | Orbit Ring", p1, p2, 0.04, 0.04, MAT["cyan_edge"])
    ring_seg.parent = pivot

# ============================================================
# 6. STARDUST PARTICLES
# ============================================================
for i in range(60):
    angle = random.uniform(0, math.tau)
    radius = random.uniform(1.0, 4.5)
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius
    z = HEAD_Z + random.uniform(-2.5, 2.5)
    
    size = random.uniform(0.02, 0.06)
    ico("Axe | Stardust", (x, y, z), (size, size, size), MAT["starlight"], 1)

# ============================================================
# 7. LIGHTING & CAMERA
# ============================================================
def area_light(name, loc, energy, color, size, target):
    data = bpy.data.lights.new(name, type="AREA")
    data.energy = energy
    data.color = color
    data.shape = "DISK"
    data.size = size
    obj = bpy.data.objects.new(name, data)
    COL.objects.link(obj)
    obj.location = loc
    direction = Vector(target) - obj.location
    obj.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
    return obj

area_light("Light | Key", (5, -8, 10), 1800, (0.8, 0.9, 1.0), 6.0, (0, 0, HEAD_Z))
area_light("Light | Cyan Edge", (6, 0, 7), 2500, (0.0, 0.9, 1.0), 4.0, (0, 0, HEAD_Z))
area_light("Light | Purple Back", (-5, 5, 5), 2000, (0.5, 0.0, 1.0), 6.0, (0, 0, HEAD_Z))

# Camera positioned to capture the curve of the blade
bpy.ops.object.camera_add(location=(10, -14, 7))
camera = bpy.context.object
camera.name = "Cosmic Camera"
target = Vector((0.5, 0, HEAD_Z)) # Slightly offset to the right
direction = target - camera.location
camera.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
camera.data.lens = 55 
scene.camera = camera
move_to_collection(camera)

# ============================================================
# 8. RENDER SETTINGS
# ============================================================
world = bpy.data.worlds.new("Cosmic Void") if not scene.world else scene.world
scene.world = world
world.use_nodes = True
bg = world.node_tree.nodes.get("Background")
if bg:
    bg.inputs["Color"].default_value = (0.005, 0.002, 0.015, 1.0)
    bg.inputs["Strength"].default_value = 0.2

available_engines = {item.identifier for item in scene.render.bl_rna.properties["engine"].enum_items}
for engine in ("BLENDER_EEVEE_NEXT", "BLENDER_EEVEE", "BLENDER_WORKBENCH"):
    if engine in available_engines:
        scene.render.engine = engine
        break

scene.render.resolution_x = 1080
scene.render.resolution_y = 1080
scene.render.film_transparent = False

try:
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"
except Exception: pass

# Glow setup
try:
    scene.use_nodes = True
    tree = scene.node_tree
    if tree is not None:
        tree.nodes.clear()
        render = tree.nodes.new("CompositorNodeRLayers")
        glare = tree.nodes.new("CompositorNodeGlare")
        output = tree.nodes.new("CompositorNodeComposite")
        glare.glare_type = "FOG_GLOW"
        glare.quality = "HIGH"
        glare.threshold = 1.0
        tree.links.new(render.outputs["Image"], glare.inputs["Image"])
        tree.links.new(glare.outputs["Image"], output.inputs["Image"])
except Exception: pass

bpy.ops.object.select_all(action="DESELECT")
for obj in COL.objects:
    obj.select_set(True)
bpy.context.view_layer.objects.active = camera

print("GALAXY AXE V3 GENERATED — TRUE AXE FEEL!")