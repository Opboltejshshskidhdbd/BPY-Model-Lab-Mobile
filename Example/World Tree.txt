import bpy
import math
import random
from mathutils import Vector

# ============================================================
# WORLD TREE — THE HEART OF ETERNITY (FIXED Z-UP & DESIGN)
# Blender 5.3
# ============================================================

random.seed(2026)

# ---------------- CONFIG ----------------
TREE_HEIGHT = 13.0
CANOPY_CLUSTERS = 120 # Increased for a fuller look
ROOT_COUNT = 12
CRYSTAL_COUNT = 32
PARTICLE_COUNT = 110
FLOATING_ISLANDS = 7

COLLECTION_NAME = "WORLD_TREE_ETERNITY"

# ---------------- CLEANUP ----------------
bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)

for col in list(bpy.data.collections):
    if col.name == COLLECTION_NAME:
        bpy.data.collections.remove(col)

COL = bpy.data.collections.new(COLLECTION_NAME)
bpy.context.scene.collection.children.link(COL)

def organize(obj):
    for c in list(obj.users_collection):
        c.objects.unlink(obj)
    COL.objects.link(obj)
    return obj

# ============================================================
# MATERIALS
# ============================================================
def mat(name, color, metallic=0, roughness=0.5, emission=None, strength=0):
    m = bpy.data.materials.new(name)
    m.diffuse_color = (*color, 1)
    m.use_nodes = True
    p = m.node_tree.nodes.get("Principled BSDF")
    if p:
        p.inputs["Base Color"].default_value = (*color, 1)
        p.inputs["Metallic"].default_value = metallic
        p.inputs["Roughness"].default_value = roughness
        if emission:
            if "Emission Color" in p.inputs:
                p.inputs["Emission Color"].default_value = (*emission, 1)
            elif "Emission" in p.inputs:
                p.inputs["Emission"].default_value = (*emission, 1)
            p.inputs["Emission Strength"].default_value = strength
    return m

M = {
    "bark": mat("WT | Ancient Bark", (0.19, 0.075, 0.035), 0.1, 0.85),
    "bark_dark": mat("WT | Dark Bark", (0.065, 0.025, 0.018), 0.1, 0.9),
    "bark_light": mat("WT | Bark Highlights", (0.36, 0.16, 0.065), 0.1, 0.75),
    "leaf": mat("WT | Emerald Leaves", (0.025, 0.34, 0.12), 0.1, 0.7),
    "leaf_light": mat("WT | Spring Leaves", (0.12, 0.62, 0.20), 0.05, 0.6),
    "leaf_dark": mat("WT | Shadow Leaves", (0.012, 0.13, 0.065), 0.05, 0.8),
    "gold": mat("WT | Ancient Gold", (0.95, 0.58, 0.13), 0.8, 0.23),
    "gold_glow": mat("WT | Golden Light", (1.0, 0.75, 0.25), 0.2, 0.2, (1.0, 0.45, 0.05), 3),
    "cyan": mat("WT | Eternal Energy", (0.02, 0.65, 0.9), 0.1, 0.2, (0.01, 0.55, 1.0), 4),
    "crystal": mat("WT | Emerald Crystal", (0.025, 0.8, 0.35), 0.3, 0.2, (0.01, 0.55, 0.12), 2),
    "violet": mat("WT | Arcane Crystal", (0.28, 0.06, 0.9), 0.2, 0.2, (0.2, 0.025, 1), 3),
    "stone": mat("WT | Ancient Stone", (0.17, 0.22, 0.28), 0.25, 0.8),
    "stone_light": mat("WT | Stone Highlights", (0.38, 0.45, 0.50), 0.3, 0.7),
    "water": mat("WT | Celestial Water", (0.015, 0.32, 0.65), 0.35, 0.2, (0.01, 0.2, 0.8), 1.5),
}

# ============================================================
# GEOMETRY HELPERS
# ============================================================
def cube(name, loc, size, material, bevel=0):
    bpy.ops.mesh.primitive_cube_add(size=1, location=loc)
    obj = bpy.context.object
    obj.name = name
    obj.dimensions = size
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    if material:
        obj.data.materials.append(material)
    if bevel > 0:
        b = obj.modifiers.new("Voxel Bevel", "BEVEL")
        b.width = bevel
        b.segments = 1
        obj.modifiers.new("Weighted Normals", "WEIGHTED_NORMAL")
    return organize(obj)

def ico(name, loc, scale, material, subdivisions=1):
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=subdivisions, radius=1, location=loc)
    obj = bpy.context.object
    obj.name = name
    obj.scale = scale
    if material:
        obj.data.materials.append(material)
    return organize(obj)

def beam(name, start, end, width, depth, material):
    a = Vector(start)
    b = Vector(end)
    delta = b - a
    obj = cube(name, (a + b) / 2, (width, depth, delta.length), material)
    obj.rotation_mode = "QUATERNION"
    obj.rotation_quaternion = delta.to_track_quat("Z", "Y")
    return obj

# ============================================================
# 1. FLOATING ISLAND (FIXED: Z-UP)
# ============================================================
cube("WT | Main Floating Island", (0, 0, -0.9), (11, 9, 1.1), M["stone"], 0.15)
cube("WT | Island Surface", (0, 0, -0.30), (10.6, 8.6, 0.22), M["leaf_dark"], 0.06)

# Hanging rocks
for i in range(45):
    x = random.uniform(-5, 5)
    y = random.uniform(-4, 4)
    z = random.uniform(-2.0, -0.8)
    ico("WT | Hanging Island Rock", (x, y, z),
        (random.uniform(0.3, 0.8), random.uniform(0.3, 0.8), random.uniform(0.35, 1.0)), M["stone"], 1)

# ============================================================
# 2. MASSIVE TREE TRUNK
# ============================================================
cube("WT | Ancient Tree Trunk", (0, 0, 5.2), (2.1, 2.0, 10.7), M["bark"], 0.12)

# Irregular bark blocks
for i in range(80):
    angle = random.uniform(0, math.tau)
    z = random.uniform(0.1, 10.0)
    radius = 1.0
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius
    size = random.uniform(0.20, 0.48)
    cube("WT | Bark Armor", (x, y, z), (size, size, random.uniform(0.25, 0.75)),
         random.choice([M["bark"], M["bark_dark"], M["bark_light"]]), 0.025)

# Trunk growth rings
for z in (1.0, 3.0, 5.0, 7.0, 9.0):
    for sx in (-1, 1):
        cube("WT | Trunk Golden Growth Mark", (sx * 1.065, 0, z), (0.045, 1.3, 0.11), M["gold"], 0.01)

# ============================================================
# 3. TWISTED ANCIENT ROOTS (FIXED: Laying on ground)
# ============================================================
for i in range(ROOT_COUNT):
    angle = math.tau * i / ROOT_COUNT
    sx, sy = math.cos(angle), math.sin(angle)
    
    start = (sx * 0.65, sy * 0.65, 1.0)
    middle = (sx * random.uniform(1.5, 2.1), sy * random.uniform(1.5, 2.1), 0.4)
    end = (sx * random.uniform(2.8, 4.0), sy * random.uniform(2.8, 4.0), -0.15)

    beam("WT | Giant Twisted Root", start, middle, 0.75, 0.65, M["bark"])
    beam("WT | Root Extension", middle, end, 0.42, 0.38, M["bark_dark"])
    beam("WT | Root Tip", end, (end[0] * 1.15, end[1] * 1.15, end[2] - 0.1), 0.18, 0.18, M["bark_light"])

# ============================================================
# 4. HUGE TREE BRANCHES
# ============================================================
branches = [
    ((0, 0, 7.0), (-3.0, 1.5, 9.0)),
    ((0, 0, 7.5), (3.2, -1.0, 9.2)),
    ((0, 0, 8.0), (-2.0, -2.8, 10.5)),
    ((0, 0, 8.4), (2.3, 2.5, 11.0)),
    ((0, 0, 9.0), (-0.7, 0.5, 12.0)),
    ((0, 0, 8.7), (0.8, -2.0, 11.5)),
]

for start, end in branches:
    beam("WT | Giant Tree Branch", start, end, 0.85, 0.75, M["bark"])
    for j in range(3):
        t = 0.45 + j * 0.16
        p = Vector(start).lerp(Vector(end), t)
        side = random.choice([-1, 1])
        tip = (p.x + side * random.uniform(0.8, 1.4), p.y + random.uniform(-0.8, 0.8), p.z + random.uniform(0.6, 1.2))
        beam("WT | Branch Extension", p, tip, 0.35, 0.30, M["bark_light"])

# ============================================================
# 5. GIANT VOXEL CANOPY
# ============================================================
canopy_centers = [
    (-3.0, 1.0, 10.0), (3.0, -1.0, 10.2), (-2.0, -2.8, 11.2),
    (2.3, 2.5, 11.6), (-0.7, 0.5, 12.3), (0.8, -2.0, 11.8),
    (0.0, 0.0, 13.0), (-4.0, -1.5, 9.7), (4.0, 1.5, 10.0)
]

for center in canopy_centers:
    cx, cy, cz = center
    for i in range(CANOPY_CLUSTERS // len(canopy_centers)):
        x = cx + random.uniform(-1.5, 1.5)
        y = cy + random.uniform(-1.5, 1.5)
        z = cz + random.uniform(-1.1, 1.1)
        size = random.uniform(0.55, 1.25)
        cube("WT | Voxel Canopy Leaf", (x, y, z), (size, size, size * random.uniform(0.55, 0.95)),
             random.choice([M["leaf"], M["leaf_light"], M["leaf_dark"]]), 0.06)

# ============================================================
# 6. ETERNAL HEART CORE (FIXED: Sharp Crystal instead of Egg)
# ============================================================
# Rotated cube to look like a diamond/crystal
heart = cube("WT | Eternal Heart Core", (0, -1.12, 6.0), (0.8, 0.4, 1.2), M["cyan"], 0.02)
heart.rotation_euler[1] = math.radians(45)

# Crystal frame
for sx in (-1, 1):
    beam("WT | Heart Gold Frame", (sx * 0.85, -1.1, 4.9), (sx * 0.85, -1.1, 7.1), 0.15, 0.15, M["gold"])

beam("WT | Heart Upper Frame", (-0.85, -1.1, 7.1), (0.85, -1.1, 7.1), 0.15, 0.15, M["gold"])
beam("WT | Heart Lower Frame", (-0.85, -1.1, 4.9), (0.85, -1.1, 4.9), 0.15, 0.15, M["gold"])

for z in (5.1, 5.5, 6.0, 6.5, 6.9):
    ico("WT | Heart Energy Node", (0, -1.38, z), (0.09, 0.06, 0.09), M["gold_glow"], 1)

# ============================================================
# 7. GIANT CELESTIAL CRYSTALS
# ============================================================
for i in range(CRYSTAL_COUNT):
    angle = random.uniform(0, math.tau)
    radius = random.uniform(1.8, 4.5)
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius
    z = random.uniform(0.0, 2.0)
    height = random.uniform(0.35, 1.25)
    
    beam("WT | Giant Emerald Crystal", (x, y, z),
         (x + random.uniform(-0.2, 0.2), y + random.uniform(-0.2, 0.2), z + height),
         random.uniform(0.15, 0.35), random.uniform(0.15, 0.35),
         random.choice([M["crystal"], M["violet"], M["cyan"]]))

# ============================================================
# 8. ANCIENT RUINS (FIXED: Proper pedestals)
# ============================================================
for i in range(8):
    angle = math.tau * i / 8
    x = math.cos(angle) * 4.2
    y = math.sin(angle) * 3.6
    height = random.uniform(0.8, 1.5)
    
    # Pedestal
    cube("WT | Ancient Ruin Pillar", (x, y, height / 2), (0.5, 0.5, height), M["stone"], 0.035)
    cube("WT | Pillar Gold Cap", (x, y, height), (0.6, 0.6, 0.15), M["gold"], 0.025)
    # Glowing crystal on top of pedestal
    ico("WT | Pedestal Crystal", (x, y, height + 0.2), (0.15, 0.15, 0.3), M["cyan"], 1)

# Broken arch
beam("WT | Ancient Broken Arch Left", (-3.5, -2.8, 0.0), (-3.5, -2.8, 2.2), 0.30, 0.30, M["stone_light"])
beam("WT | Ancient Broken Arch Top", (-3.5, -2.8, 2.2), (-1.8, -2.8, 2.5), 0.30, 0.30, M["stone_light"])

# ============================================================
# 9. FLOATING MINI ISLANDS
# ============================================================
for i in range(FLOATING_ISLANDS):
    angle = math.tau * i / FLOATING_ISLANDS
    radius = random.uniform(7.0, 9.0)
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius
    z = random.uniform(3.0, 8.0)
    
    ico("WT | Floating Mini Island", (x, y, z),
        (random.uniform(0.7, 1.4), random.uniform(0.7, 1.4), random.uniform(0.4, 0.8)), M["stone"], 1)
    for j in range(4):
        ico("WT | Mini Island Foliage",
            (x + random.uniform(-0.5, 0.5), y + random.uniform(-0.5, 0.5), z + 0.5),
            (0.25, 0.25, 0.3), M["leaf"], 1)

# ============================================================
# 10. WATERFALLS
# ============================================================
for sx in (-1, 1):
    x = sx * 4.2
    cube("WT | Celestial Waterfall", (x, 0, -1.4), (0.55, 0.65, 2.4), M["water"], 0.025)
    for i in range(8):
        y = random.uniform(-0.3, 0.3)
        cube("WT | Waterfall Highlight", (x + random.uniform(-0.2, 0.2), y, -1.4),
             (0.06, 0.08, random.uniform(0.3, 0.8)), M["cyan"])

# ============================================================
# 11. MAGICAL FLOATING LEAVES
# ============================================================
for i in range(75):
    x = random.uniform(-5.0, 5.0)
    y = random.uniform(-4.5, 4.5)
    z = random.uniform(2.0, 13.0)
    leaf = cube("WT | Floating Magical Leaf", (x, y, z),
                (random.uniform(0.10, 0.24), random.uniform(0.20, 0.40), 0.045),
                random.choice([M["leaf_light"], M["gold_glow"], M["cyan"]]))
    leaf.rotation_euler[0] = random.uniform(-1, 1)
    leaf.rotation_euler[1] = random.uniform(-0.5, 0.5)

# ============================================================
# 12. MAGICAL PARTICLES
# ============================================================
for i in range(PARTICLE_COUNT):
    x = random.uniform(-6, 6)
    y = random.uniform(-5, 5)
    z = random.uniform(0, 14)
    size = random.uniform(0.025, 0.08)
    ico("WT | Eternal Particle", (x, y, z), (size, size, size),
        random.choice([M["cyan"], M["gold_glow"], M["violet"]]), 1)

# ============================================================
# 13. ROOT ENERGY VEINS
# ============================================================
for i in range(16):
    angle = math.tau * i / 16
    x1, y1 = math.cos(angle) * 1.1, math.sin(angle) * 1.1
    x2, y2 = math.cos(angle) * 2.8, math.sin(angle) * 2.8
    beam("WT | Root Energy Vein", (x1, y1, -0.12), (x2, y2, -0.12), 0.045, 0.045, M["cyan"])

# ============================================================
# 14. GOLDEN ORBITAL RINGS (FIXED: Horizontal around Z)
# ============================================================
def ring(name, center, radius, material, segments=40):
    cx, cy, cz = center
    for i in range(segments):
        a = math.tau * i / segments
        b = math.tau * (i + 1) / segments
        p1 = (cx + math.cos(a) * radius, cy + math.sin(a) * radius, cz)
        p2 = (cx + math.cos(b) * radius, cy + math.sin(b) * radius, cz)
        beam(name, p1, p2, 0.055, 0.055, material)

ring("WT | Eternal Golden Halo", (0, 0, 11.0), 5.7, M["gold"], 48)
ring("WT | Emerald Energy Halo", (0, 0, 10.5), 6.1, M["cyan"], 48)

# ============================================================
# 15. LIGHTING
# ============================================================
def area_light(name, loc, energy, color, size, target):
    data = bpy.data.lights.new(name, "AREA")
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

area_light("WT | Main Sunlight", (6, -12, 10), 2500, (0.65, 0.85, 1.0), 8, (0, 0, 5))
area_light("WT | Emerald Rim", (-7, 6, 5), 2200, (0.03, 1.0, 0.25), 6, (0, 0, 6))
area_light("WT | Golden Backlight", (3, 8, -7), 2400, (1.0, 0.60, 0.15), 5, (0, 0, 7))
area_light("WT | Blue Fill", (-5, -4, -8), 1400, (0.05, 0.35, 1.0), 7, (0, 0, 6))

# ============================================================
# 16. CAMERA
# ============================================================
bpy.ops.object.camera_add(location=(18, -25, 15))
camera = bpy.context.object
camera.name = "WT | Cinematic Camera"
target = Vector((0, 0, 6))
direction = target - camera.location
camera.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
camera.data.type = "ORTHO"
camera.data.ortho_scale = 18
bpy.context.scene.camera = camera
organize(camera)

# ============================================================
# 17. WORLD AND RENDER
# ============================================================
scene = bpy.context.scene
world = bpy.data.worlds.new("WT | Eternal Sky") if not scene.world else scene.world
scene.world = world
world.use_nodes = True
bg = world.node_tree.nodes.get("Background")
if bg:
    bg.inputs["Color"].default_value = (0.008, 0.025, 0.065, 1)
    bg.inputs["Strength"].default_value = 0.4

engines = {item.identifier for item in scene.render.bl_rna.properties["engine"].enum_items}
for engine in ("BLENDER_EEVEE_NEXT", "BLENDER_EEVEE", "BLENDER_WORKBENCH"):
    if engine in engines:
        scene.render.engine = engine
        break

scene.render.resolution_x = 1200
scene.render.resolution_y = 1400
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = "PNG"

try:
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"
except Exception: pass

# Optional glow compositor
try:
    scene.use_nodes = True
    tree = scene.node_tree
    tree.nodes.clear()
    render = tree.nodes.new("CompositorNodeRLayers")
    glare = tree.nodes.new("CompositorNodeGlare")
    output = tree.nodes.new("CompositorNodeComposite")
    glare.glare_type = "FOG_GLOW"
    glare.quality = "MEDIUM"
    tree.links.new(render.outputs["Image"], glare.inputs["Image"])
    tree.links.new(glare.outputs["Image"], output.inputs["Image"])
except Exception as e:
    print("Compositor skipped:", e)

bpy.ops.object.select_all(action="DESELECT")
camera.select_set(True)
bpy.context.view_layer.objects.active = camera

print("WORLD TREE GENERATED SUCCESSFULLY (AXES FIXED)")