import bpy
import math
import random
from mathutils import Vector

# ============================================================
# THE FALLEN TITAN (FIXED AXES: Z-UP SYSTEM)
# Procedural skeletal dragon and volcanic island
# ============================================================

random.seed(91)

CFG = {
    "COLLECTION": "THE_FALLEN_TITAN",
    "TERRAIN_BLOCKS": 650,
    "SPINE_SEGMENTS": 24,
    "RIB_PAIRS": 9,
    "TAIL_SEGMENTS": 17,
    "WING_RIBS": 7,
    "PARTICLES": 55,
}

# ---------------------- COLLECTION --------------------------
old = bpy.data.collections.get(CFG["COLLECTION"])
if old:
    for obj in list(old.objects):
        bpy.data.objects.remove(obj, do_unlink=True)
    bpy.data.collections.remove(old)

collection = bpy.data.collections.new(CFG["COLLECTION"])
bpy.context.scene.collection.children.link(collection)

def own(obj):
    for col in list(obj.users_collection):
        col.objects.unlink(obj)
    collection.objects.link(obj)
    return obj

# ---------------------- MATERIALS ---------------------------
def material(name, color, metallic=0.0, roughness=0.8, emission=0.0):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*color, 1)
    mat.use_nodes = True

    shader = mat.node_tree.nodes.get("Principled BSDF")
    if shader:
        shader.inputs["Base Color"].default_value = (*color, 1)
        shader.inputs["Metallic"].default_value = metallic
        shader.inputs["Roughness"].default_value = roughness

        if emission > 0:
            inp = shader.inputs.get("Emission Color")
            if inp:
                inp.default_value = (*color, 1)

            inp = shader.inputs.get("Emission Strength")
            if inp:
                inp.default_value = emission
    return mat

BONE = material("Bone | Ancient Ivory", (0.76, 0.68, 0.49))
BONE_LIGHT = material("Bone | Highlights", (0.94, 0.84, 0.65))
BONE_DARK = material("Bone | Aged Shadows", (0.38, 0.29, 0.20))
STONE = material("Volcano | Obsidian", (0.055, 0.065, 0.085))
STONE_LIGHT = material("Volcano | Basalt", (0.14, 0.16, 0.19))
LAVA = material("Lava | Molten Crimson", (1.0, 0.035, 0.008), 0, 0.35, 4)
LAVA_GOLD = material("Lava | Hot Core", (1.0, 0.28, 0.025), 0, 0.3, 5)
SOUL = material("Soulfire | Violet", (0.47, 0.035, 1.0), 0, 0.25, 5)
DARK = material("Eye Socket | Void", (0.012, 0.006, 0.025))
PARTICLE = material("Ash | Violet Spark", (0.55, 0.20, 1.0), 0, 0.3, 3)

# ---------------------- HELPERS -----------------------------
def cube(name, loc, size, mat, bevel=0.0):
    bpy.ops.mesh.primitive_cube_add(size=1, location=loc)
    obj = own(bpy.context.object)
    obj.name = name
    obj.dimensions = size

    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)

    if mat:
        obj.data.materials.append(mat)

    if bevel > 0:
        mod = obj.modifiers.new("Bone Edge Softening", "BEVEL")
        mod.width = min(bevel, min(size) * 0.15)
        mod.segments = 1
        obj.modifiers.new("Weighted Normals", "WEIGHTED_NORMAL")

    return obj

def ico(name, loc, size, mat, subdivisions=1):
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=subdivisions, radius=1, location=loc)
    obj = own(bpy.context.object)
    obj.name = name
    obj.scale = size

    if mat:
        obj.data.materials.append(mat)
    return obj

def beam(name, start, end, width, mat, depth=None):
    a = Vector(start)
    b = Vector(end)
    delta = b - a

    obj = cube(
        name,
        (a + b) * 0.5,
        (width, depth if depth is not None else width, delta.length),
        mat,
    )
    obj.rotation_mode = "QUATERNION"
    obj.rotation_quaternion = Vector((0, 0, 1)).rotation_difference(delta.normalized())
    return obj

def cylinder(name, loc, radius, depth, mat, vertices=8):
    bpy.ops.mesh.primitive_cylinder_add(vertices=vertices, radius=radius, depth=depth, location=loc)
    obj = own(bpy.context.object)
    obj.name = name
    if mat:
        obj.data.materials.append(mat)
    return obj

# ---------------------- VOLCANIC ISLAND --------------------
# FIXED: Island now occupies X-Y plane. Z is height.
blocks = 0
step = 0.85

for ix in range(-11, 12):
    for iy in range(-8, 9):
        x = ix * step
        y = iy * step
        
        angle = math.atan2(y, x)
        edge = 1.0 + 0.08 * math.sin(angle * 5) + 0.05 * math.cos(angle * 8)
        d = math.sqrt((x / 9.4) ** 2 + (y / 7.0) ** 2)

        if d > edge: continue
        if blocks >= CFG["TERRAIN_BLOCKS"]: break

        # Top layer of terrain
        cube("Island | Obsidian Top", (x, y, -0.2 + random.uniform(-0.08, 0.05)),
             (step, step, 0.65), random.choice([STONE, STONE, STONE_LIGHT]))
        blocks += 1

        # Middle layer
        if random.random() < 0.65:
            cube("Island | Dark Rock Layer", (x, y, -0.78), (step, step, 0.72), STONE)
            blocks += 1

        # Underside hanging rocks
        if d < 0.72 and random.random() < 0.6:
            for layer in range(2, 6):
                if random.random() < 0.18: continue
                cube("Island | Underside", (x + random.uniform(-0.12, 0.12), y, -layer * 0.75),
                     (step, step, 0.82), random.choice([STONE, STONE_LIGHT]))
                blocks += 1
                if blocks >= CFG["TERRAIN_BLOCKS"]: break
    if blocks >= CFG["TERRAIN_BLOCKS"]: break

# Jagged volcanic peaks
for i in range(24):
    angle = random.uniform(0, math.tau)
    radius = random.uniform(6.8, 9.1)
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius * 0.72
    height = random.uniform(0.8, 2.7)

    peak = ico("Volcano | Jagged Peak", (x, y, height * 0.30),
               (0.55, 0.65, height), random.choice([STONE, STONE_LIGHT]), 1)
    peak.rotation_euler[0] = random.uniform(-0.35, 0.35)

# ---------------------- LAVA CHANNELS ----------------------
for path in range(8):
    x = random.uniform(-6, 6)
    y = random.uniform(-4.5, 4.5)
    direction = random.choice([-1, 1])

    for i in range(random.randint(4, 8)):
        x += direction * random.uniform(0.35, 0.85)
        y += random.uniform(-0.40, 0.40)
        if abs(x) > 8 or abs(y) > 5.8: break

        cube("Lava | Fissure", (x, y, 0.145),
             (random.uniform(0.12, 0.22), random.uniform(0.45, 0.85), 0.045), 
             random.choice([LAVA, LAVA_GOLD]))

# ---------------------- DRAGON BODY PLAN -------------------
# FIXED: Swapped Y and Z so Dragon lays flat on the X-Y plane
def spine_point(t):
    x = -5.2 + 10.4 * t
    y = 0.8 + 1.0 * math.sin(t * math.pi * 1.35)
    z = 0.65 + 0.18 * math.sin(t * math.pi * 2)
    return Vector((x, y, z))

def make_vertebra(name, point, size, mat=BONE):
    ico(name + " | Body", point, (size * 0.85, size, size * 0.75), mat, 1)
    for side in (-1, 1):
        ico(name + " | Side Process", (point.x, point.y + side * size * 0.72, point.z - size * 0.15),
            (size * 0.48, size * 0.48, size * 0.48), BONE_DARK if size < 0.5 else mat, 1)

for i in range(CFG["SPINE_SEGMENTS"]):
    t = i / (CFG["SPINE_SEGMENTS"] - 1)
    point = spine_point(t)
    size = 0.38 + 0.15 * math.sin(t * math.pi)

    make_vertebra("Dragon | Vertebra", point, size, random.choice([BONE, BONE, BONE_LIGHT]))

    if i % 2 == 0:
        beam("Dragon | Neural Spine", point, (point.x, point.y, point.z + size * 1.5), 0.17, BONE_DARK)

# ---------------------- GIANT RIB CAGE ---------------------
for i in range(CFG["RIB_PAIRS"]):
    t = 0.25 + i * 0.057
    p = spine_point(t)
    rib_length = 1.45 + 0.45 * math.sin(t * math.pi)

    for side in (-1, 1):
        start = (p.x, p.y + side * 0.18, p.z - 0.05)
        middle = (p.x - 0.22, p.y + side * rib_length * 0.65, p.z + 0.75)
        end = (p.x + 0.22, p.y + side * rib_length, p.z + 0.16)

        beam("Dragon | Rib Upper", start, middle, 0.19, BONE, 0.22)
        beam("Dragon | Rib Lower", middle, end, 0.17, BONE_LIGHT, 0.20)
        ico("Dragon | Rib Joint", middle, (0.19, 0.19, 0.19), BONE_DARK, 1)

# ---------------------- TAIL -------------------------------
for i in range(CFG["TAIL_SEGMENTS"]):
    t = i / (CFG["TAIL_SEGMENTS"] - 1)
    x = 4.7 + t * 4.2
    y = 1.8 + 1.15 * math.sin(t * math.pi * 1.5)
    z = 0.35 - t * 0.18
    size = 0.42 * (1.0 - t * 0.78)

    make_vertebra("Dragon | Tail Vertebra", Vector((x, y, z)), size)

    if i % 3 == 0:
        beam("Dragon | Tail Spike", (x, y, z + size * 0.2), (x + 0.12, y + 0.10, z + size * 1.5), max(0.08, size * 0.38), BONE_DARK)

ico("Dragon | Tail Blade", (9.05, 2.6, 0.10), (0.80, 0.50, 0.22), BONE, 1)
beam("Dragon | Tail Blade Tip", (9.25, 2.6, 0.10), (10.0, 2.95, 0.12), 0.18, BONE_LIGHT)

# ---------------------- DRAGON SKULL -----------------------
SKULL = Vector((-6.1, 0.55, 0.95)) # x, y, z
ico("Dragon | Cranium", SKULL, (1.55, 1.25, 1.10), BONE, 2)

for side in (-1, 1):
    beam("Dragon | Brow Ridge", (SKULL.x - 0.35, SKULL.y + side * 0.42, SKULL.z + 0.65),
         (SKULL.x - 0.95, SKULL.y + side * 0.92, SKULL.z + 0.52), 0.34, BONE_LIGHT)

for side in (-1, 1):
    socket = (SKULL.x - 0.42, SKULL.y + side * 0.78, SKULL.z + 0.30)
    ico("Dragon | Eye Socket", socket, (0.38, 0.22, 0.37), DARK, 1)
    ico("Dragon | Soulfire Eye", (socket[0] - 0.08, socket[1] + side * 0.12, socket[2] + 0.02), (0.20, 0.16, 0.20), SOUL, 2)

for side in (-1, 1):
    beam("Dragon | Great Horn Base", (SKULL.x + 0.15, SKULL.y + side * 0.60, SKULL.z + 0.65),
         (SKULL.x + 0.75, SKULL.y + side * 1.0, SKULL.z + 1.55), 0.42, BONE)
    beam("Dragon | Great Horn Tip", (SKULL.x + 0.75, SKULL.y + side * 1.0, SKULL.z + 1.55),
         (SKULL.x + 1.45, SKULL.y + side * 1.12, SKULL.z + 2.15), 0.20, BONE_LIGHT)

ico("Dragon | Upper Snout", (SKULL.x - 1.25, SKULL.y, SKULL.z - 0.22), (1.05, 0.70, 0.48), BONE, 1)
beam("Dragon | Lower Jaw", (SKULL.x - 0.55, SKULL.y, SKULL.z - 0.70), (SKULL.x - 1.85, SKULL.y, SKULL.z - 0.55), 0.34, BONE_DARK, 0.65)
beam("Dragon | Nose Ridge", (SKULL.x - 0.9, SKULL.y, SKULL.z + 0.17), (SKULL.x - 1.85, SKULL.y, SKULL.z + 0.05), 0.18, BONE_LIGHT)

for i in range(7):
    x = SKULL.x - 0.65 - i * 0.19
    for side in (-1, 1):
        beam("Dragon | Fang", (x, SKULL.y + side * 0.34, SKULL.z - 0.27),
             (x - 0.06, SKULL.y + side * 0.35, SKULL.z - 0.66), 0.105, BONE_LIGHT)

for side in (-1, 1):
    beam("Dragon | Cheekbone", (SKULL.x - 0.15, SKULL.y + side * 0.75, SKULL.z - 0.15),
         (SKULL.x - 0.90, SKULL.y + side * 0.82, SKULL.z - 0.48), 0.22, BONE)

# ---------------------- SKELETAL WINGS ---------------------
for side in (-1, 1):
    root = Vector((0.3, side * 0.8, 0.85))
    shoulder = Vector((0.0, side * 1.1, 1.25))
    elbow = Vector((1.15, side * 3.4, 2.5))
    tip = Vector((2.2, side * 5.6, 2.1))

    beam("Dragon | Wing Humerus", root, elbow, 0.31, BONE)
    beam("Dragon | Wing Forearm", elbow, tip, 0.23, BONE_LIGHT)
    ico("Dragon | Wing Joint", elbow, (0.34, 0.34, 0.34), BONE_DARK, 1)

    for i in range(CFG["WING_RIBS"]):
        t = i / (CFG["WING_RIBS"] - 1)
        end = Vector((0.4 + t * 3.4, side * (1.3 + t * 4.7), 1.0 + math.sin(t * math.pi) * 1.3))
        beam("Dragon | Wing Finger", elbow, end, 0.14 - t * 0.035, BONE)
        ico("Dragon | Wing Finger Joint", end, (0.10, 0.10, 0.10), BONE_LIGHT, 1)

    for i in range(5):
        t = i / 4
        x = 0.55 + t * 2.6
        y = side * (1.8 + t * 3.4)
        z = 1.15 + math.sin(t * math.pi) * 0.7
        cube("Dragon | Torn Wing Fragment", (x, y, z), (0.48, 0.65, 0.055), STONE)

# ---------------------- SKELETAL LEGS ----------------------
for side in (-1, 1):
    for x in (-2.8, 2.2):
        hip = Vector((x, side * 0.95, 0.75))
        knee = Vector((x + 0.35, side * 1.65, 0.38))
        ankle = Vector((x - 0.10, side * 2.1, 0.12))

        beam("Dragon | Leg Bone", hip, knee, 0.38, BONE)
        ico("Dragon | Knee Joint", knee, (0.30, 0.30, 0.30), BONE_DARK)
        beam("Dragon | Shin Bone", knee, ankle, 0.24, BONE_LIGHT)
        cube("Dragon | Foot", (x - 0.20, side * 2.15, 0.09), (0.80, 0.65, 0.24), BONE)

        for claw in range(3):
            y = side * (1.88 + claw * 0.23)
            beam("Dragon | Claw", (x - 0.45, y, 0.09), (x - 0.88, y + side * 0.08, -0.02), 0.13, BONE_DARK)

# ---------------------- FLOATING ROCKS ---------------------
for i in range(16):
    angle = random.uniform(0, math.tau)
    radius = random.uniform(10.0, 14.0)
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius * 0.72
    z = random.uniform(-4.0, 2.0)
    size = random.uniform(0.45, 1.1)

    rock = ico("Sky | Floating Basalt", (x, y, z), (size, size * 0.9, size * 1.2), STONE_LIGHT, 1)
    rock.rotation_euler = (random.uniform(-0.5, 0.5), random.uniform(-0.5, 0.5), random.uniform(-0.4, 0.4))

# ---------------------- SOUL PARTICLES ---------------------
for i in range(CFG["PARTICLES"]):
    angle = random.uniform(0, math.tau)
    radius = random.uniform(4.0, 12.0)
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius
    z = random.uniform(0.2, 6.0)
    size = random.uniform(0.045, 0.12)

    ico("Soul | Floating Ember", (x, y, z), (size, size, size), PARTICLE, 1)

# ---------------------- LIGHTING ---------------------------
world = bpy.context.scene.world
if world is None:
    world = bpy.data.worlds.new("Fallen Titan World")
    bpy.context.scene.world = world
world.use_nodes = True
world.node_tree.nodes["Background"].inputs["Color"].default_value = (0.025, 0.018, 0.055, 1)
world.node_tree.nodes["Background"].inputs["Strength"].default_value = 0.35

def area_light(name, loc, target, power, color, size):
    data = bpy.data.lights.new(name, "AREA")
    data.energy = power
    data.color = color
    data.shape = "DISK"
    data.size = size

    obj = bpy.data.objects.new(name, data)
    collection.objects.link(obj)
    obj.location = loc

    direction = Vector(target) - obj.location
    obj.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
    return obj

# Fixed Light Coordinates for Z-up
area_light("Lighting | Blood Moon", (-5, -9, 13), (0, 0, 0), 2200, (1.0, 0.20, 0.12), 9)
area_light("Lighting | Violet Rim", (2, 12, 10), (0, 0, 1), 2600, (0.42, 0.15, 1.0), 8)
area_light("Lighting | Bone Fill", (-12, 0, 7), (-2, 0, 1), 1500, (0.65, 0.80, 1.0), 10)

# ---------------------- CAMERA -----------------------------
bpy.ops.object.camera_add(location=(-18, -23, 15))
camera = own(bpy.context.object)
camera.name = "Fallen Titan | Hero Camera"

target = Vector((0, 0, 1.0))
direction = target - camera.location

camera.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
camera.data.lens = 42
camera.data.dof.use_dof = False

scene = bpy.context.scene
scene.camera = camera

# ---------------------- RENDER ENGINE ----------------------
available = {item.identifier for item in scene.render.bl_rna.properties["engine"].enum_items}
if "BLENDER_EEVEE_NEXT" in available:
    scene.render.engine = "BLENDER_EEVEE_NEXT"
elif "BLENDER_EEVEE" in available:
    scene.render.engine = "BLENDER_EEVEE"
elif "BLENDER_WORKBENCH" in available:
    scene.render.engine = "BLENDER_WORKBENCH"

scene.render.resolution_x = 1100
scene.render.resolution_y = 900
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = "PNG"

try: scene.view_settings.view_transform = "AgX"
except Exception: pass
try: scene.view_settings.look = "AgX - Medium High Contrast"
except Exception: pass

# ---------------------- OPTIONAL GLOW ----------------------
try:
    scene.use_nodes = True
    tree = scene.node_tree
    if tree is not None:
        tree.nodes.clear()
        render = tree.nodes.new("CompositorNodeRLayers")
        glow = tree.nodes.new("CompositorNodeGlare")
        output = tree.nodes.new("CompositorNodeComposite")

        glow.glare_type = "FOG_GLOW"
        glow.quality = "MEDIUM"
        glow.threshold = 1.5

        tree.links.new(render.outputs["Image"], glow.inputs["Image"])
        tree.links.new(glow.outputs["Image"], output.inputs["Image"])
except Exception as err:
    print("Optional glow unavailable:", err)

# ---------------------- FINISH -----------------------------
bpy.ops.object.select_all(action="DESELECT")
for obj in collection.objects:
    obj.select_set(True)
bpy.context.view_layer.objects.active = camera

print("=" * 55)
print("THE FALLEN TITAN GENERATED (AXES FIXED)")
print("=" * 55)