import bpy
import math
import random
from mathutils import Vector, Quaternion

# ============================================================
# GODSLAYER — THE SWORD THAT SHATTERED HEAVEN (FIXED AXES)
# ============================================================

random.seed(73)

# ---------------- CONFIGURATION ----------------
PREFIX = "GODSLAYER"
COLLECTION_NAME = "GODSLAYER_LEGENDARY_WEAPON"

BLADE_BOTTOM = 3.0
BLADE_TOP = 9.0
BLADE_WIDTH = 1.45
BLADE_THICKNESS = 0.38

PARTICLE_COUNT = 65
ROCK_COUNT = 32
BASE_ROCK_COUNT = 65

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
    "obsidian": make_mat("GS | Abyssal Obsidian", (0.025, 0.018, 0.045), 0.75, 0.24),
    "black_metal": make_mat("GS | Black Forged Metal", (0.075, 0.065, 0.095), 0.88, 0.22),
    "steel": make_mat("GS | Ancient Silver Steel", (0.48, 0.52, 0.62), 0.9, 0.2),
    "edge": make_mat("GS | Blade Edge", (0.8, 0.82, 0.95), 0.92, 0.16),
    "dark_steel": make_mat("GS | Shadow Steel", (0.16, 0.17, 0.24), 0.85, 0.28),
    "gold": make_mat("GS | Celestial Gold", (0.95, 0.48, 0.075), 0.8, 0.22),
    "gold_light": make_mat("GS | Gold Highlights", (1.0, 0.78, 0.25), 0.7, 0.2, (1.0, 0.34, 0.035), 0.6),
    "crimson": make_mat("GS | Crimson Energy", (0.8, 0.012, 0.045), 0.25, 0.24, (1.0, 0.005, 0.025), 4.0),
    "red_dark": make_mat("GS | Blood Rune Metal", (0.22, 0.008, 0.025), 0.55, 0.25),
    "lava": make_mat("GS | Molten Lava", (1.0, 0.12, 0.008), 0.15, 0.3, (1.0, 0.055, 0.002), 4.5),
    "violet": make_mat("GS | Void Soulfire", (0.22, 0.035, 1.0), 0.1, 0.25, (0.15, 0.025, 1.0), 4.0),
    "crystal": make_mat("GS | Crimson Crystal", (0.65, 0.025, 0.12), 0.35, 0.22, (1.0, 0.008, 0.035), 2.5),
    "stone": make_mat("GS | Volcanic Basalt", (0.095, 0.085, 0.12), 0.15, 0.8),
    "stone_light": make_mat("GS | Basalt Highlights", (0.2, 0.18, 0.24), 0.2, 0.65),
    "ground": make_mat("GS | Display Platform", (0.035, 0.028, 0.055), 0.35, 0.6),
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
        mod = obj.modifiers.new("Forged Edge Highlights", "BEVEL")
        mod.width = bevel
        mod.segments = 1
        normal = obj.modifiers.new("Weighted Face Normals", "WEIGHTED_NORMAL")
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

def cylinder(name, loc, radius, depth, mat, vertices=8, rotation=None):
    bpy.ops.mesh.primitive_cylinder_add(vertices=vertices, radius=radius, depth=depth, location=loc)
    obj = bpy.context.object
    obj.name = name
    if rotation is not None:
        obj.rotation_euler = rotation
    if mat:
        obj.data.materials.append(mat)
    bevel = obj.modifiers.new("Small Machined Bevel", "BEVEL")
    bevel.width = min(radius * 0.12, 0.045)
    bevel.segments = 1
    obj.modifiers.new("Weighted Normals", "WEIGHTED_NORMAL")
    return move_to_collection(obj)

def octagonal_plate(name, loc, width, height, depth, mat):
    x, y, z = loc
    cut = width * 0.17
    outline = [
        (-width / 2 + cut, 0), ( width / 2 - cut, 0), ( width / 2, height * 0.16),
        ( width / 2, height * 0.78), ( width * 0.24, height), (-width * 0.24, height),
        (-width / 2, height * 0.78), (-width / 2, height * 0.16),
    ]
    verts = []
    for yy in (-depth / 2, depth / 2):
        for xx, zz in outline:
            verts.append((x + xx, y + yy, z + zz))
    n = len(outline)
    faces = []
    faces.append(tuple(range(n - 1, -1, -1)))
    faces.append(tuple(range(n, 2 * n)))
    for i in range(n):
        j = (i + 1) % n
        faces.append((i, j, n + j, n + i))
    mesh = bpy.data.meshes.new(name + "_Mesh")
    mesh.from_pydata(verts, [], faces)
    mesh.materials.append(mat)
    mesh.update()
    obj = bpy.data.objects.new(name, mesh)
    COL.objects.link(obj)
    bevel = obj.modifiers.new("Angular Forged Bevel", "BEVEL")
    bevel.width = min(depth * 0.14, 0.045)
    bevel.segments = 1
    obj.modifiers.new("Weighted Normals", "WEIGHTED_NORMAL")
    return obj

def rune_line(name, x1, z1, x2, z2, y, mat, width=0.045):
    return beam(name, (x1, y, z1), (x2, y, z2), width, 0.035, mat)

# ============================================================
# 1. DISPLAY PLATFORM (FIXED: Made it flat)
# ============================================================
cube("GS | Floating Display Plinth", (0, 0, -0.85), (8.8, 5.6, 0.65), MAT["ground"], 0.12)
cube("GS | Gold Lower Trim", (0, 0, -0.56), (8.45, 5.25, 0.10), MAT["gold"], 0.035)
cube("GS | Upper Obsidian Slab", (0, 0, -0.40), (8.15, 4.95, 0.24), MAT["obsidian"], 0.07)

for sx in (-1, 1):
    for sy in (-1, 1):
        cube("GS | Corner Armor", (sx * 3.75, sy * 2.2, -0.22), (0.48, 0.48, 0.28), MAT["black_metal"], 0.045)
        ico("GS | Corner Gold Rivet", (sx * 3.75, sy * 2.2, -0.055), (0.10, 0.10, 0.07), MAT["gold_light"], 1)

for x in (-3.15, -2.45, 2.45, 3.15):
    cube("GS | Platform Inlay", (x, 0, -0.265), (0.045, 3.9, 0.025), MAT["gold"], 0.008)

# ============================================================
# 2. BLADE BODY
# ============================================================
octagonal_plate("GS | Main Obsidian Blade", (0, 0.10, BLADE_BOTTOM), 1.70, 5.65, BLADE_THICKNESS, MAT["obsidian"])
octagonal_plate("GS | Silver Blade Face", (0, -0.115, BLADE_BOTTOM + 0.12), 1.43, 5.30, 0.095, MAT["steel"])
octagonal_plate("GS | Central Blood Channel", (0, -0.180, BLADE_BOTTOM + 0.30), 0.56, 4.72, 0.065, MAT["red_dark"])
octagonal_plate("GS | Living Crimson Core", (0, -0.225, BLADE_BOTTOM + 0.37), 0.19, 4.38, 0.055, MAT["crimson"])

cube("GS | Central Spine", (0, -0.255, 5.65), (0.11, 0.075, 3.85), MAT["gold"], 0.025)

for sx in (-1, 1):
    beam("GS | Blade Edge Rail", (sx * 0.56, -0.22, 3.32), (sx * 0.56, -0.22, 8.05), 0.11, 0.075, MAT["edge"])
    beam("GS | Inner Dark Groove", (sx * 0.38, -0.245, 3.52), (sx * 0.38, -0.245, 7.90), 0.065, 0.045, MAT["black_metal"])

beam("GS | Left Tip", (-0.58, -0.22, 7.90), (0, -0.22, 8.92), 0.15, 0.10, MAT["edge"])
beam("GS | Right Tip", (0.58, -0.22, 7.90), (0, -0.22, 8.92), 0.15, 0.10, MAT["edge"])
ico("GS | Blade Apex", (0, -0.25, 8.87), (0.14, 0.10, 0.19), MAT["gold_light"], 1)

for i in range(6):
    z = 3.70 + i * 0.58
    beam("GS | Obsidian Serration", (-0.72, 0.12, z), (-1.03, 0.12, z + 0.25), 0.20, 0.22, MAT["black_metal"])

# ============================================================
# 3. CRIMSON RUNES
# ============================================================
rune_y = -0.305
rune_shapes = [
    [(-0.17, 4.00, 0.17, 4.22), (0.17, 4.22, -0.12, 4.43), (-0.12, 4.43, 0.15, 4.62)],
    [(-0.16, 4.78, 0.15, 4.78), (0.0, 4.78, 0.0, 5.10), (-0.16, 5.10, 0.15, 5.10)],
    [(-0.14, 5.32, 0.14, 5.55), (0.14, 5.55, -0.14, 5.77), (-0.14, 5.77, 0.14, 5.77)],
    [(-0.15, 6.00, 0.15, 6.00), (-0.15, 6.00, 0.0, 6.26), (0.15, 6.00, 0.0, 6.26)],
    [(-0.15, 6.49, 0.15, 6.70), (0.15, 6.70, -0.15, 6.91), (-0.15, 6.91, 0.15, 6.91)],
    [(-0.16, 7.12, 0.16, 7.12), (0.0, 7.12, 0.0, 7.43), (-0.16, 7.43, 0.16, 7.43)],
]

for rune_index, segments in enumerate(rune_shapes):
    for segment_index, (x1, z1, x2, z2) in enumerate(segments):
        rune_line("GS | Raised Crimson Rune", x1, z1, x2, z2, rune_y, MAT["gold_light"] if segment_index == 1 else MAT["crimson"], 0.055)
    z_mid = 4.15 + rune_index * 0.55
    ico("GS | Rune Energy Node", (0, -0.34, z_mid), (0.065, 0.045, 0.065), MAT["gold_light"], 1)

for sx in (-1, 1):
    for i in range(5):
        z = 4.0 + i * 0.70
        beam("GS | Side Rune Mark", (sx * 0.78, -0.02, z), (sx * 0.91, -0.02, z + 0.20), 0.075, 0.045, MAT["crimson"])

# ============================================================
# 4. CROSSGUARD
# ============================================================
cube("GS | Guard Core", (0, -0.12, 3.10), (2.55, 0.38, 0.35), MAT["black_metal"], 0.075)
cube("GS | Guard Gold Stripe", (0, -0.335, 3.10), (2.20, 0.065, 0.12), MAT["gold"], 0.025)

beam("GS | Left Guard Wing", (-0.85, -0.12, 3.12), (-1.45, -0.12, 3.67), 0.30, 0.36, MAT["dark_steel"], 0.025)
beam("GS | Right Guard Wing", (0.85, -0.12, 3.12), (1.45, -0.12, 3.67), 0.30, 0.36, MAT["dark_steel"], 0.025)
beam("GS | Left Wing Gold Inlay", (-0.95, -0.325, 3.22), (-1.40, -0.325, 3.61), 0.075, 0.045, MAT["gold_light"])
beam("GS | Right Wing Gold Inlay", (0.95, -0.325, 3.22), (1.40, -0.325, 3.61), 0.075, 0.045, MAT["gold_light"])

for sx in (-1, 1):
    beam("GS | Guard Outer Spike", (sx * 1.30, -0.08, 3.50), (sx * 1.78, -0.08, 3.92), 0.17, 0.22, MAT["edge"])
    beam("GS | Guard Lower Spike", (sx * 0.95, -0.08, 3.08), (sx * 1.18, -0.08, 2.78), 0.17, 0.22, MAT["gold"])

octagonal_plate("GS | Guard Crest", (0, -0.39, 3.17), 0.64, 0.62, 0.16, MAT["gold"])
ico("GS | Guard Crimson Jewel", (0, -0.51, 3.42), (0.20, 0.10, 0.22), MAT["crimson"], 1)

# ============================================================
# 5. GRIP AND POMMEL
# ============================================================
cube("GS | Handle Core", (0, -0.05, 2.35), (0.44, 0.38, 1.20), MAT["obsidian"], 0.06)
for i in range(7):
    z = 1.85 + i * 0.16
    cube("GS | Handle Wrap", (0, -0.265, z), (0.48, 0.10, 0.065), MAT["gold"] if i in (0, 6) else MAT["dark_steel"], 0.015)

for sx in (-1, 1):
    cube("GS | Handle Side Rail", (sx * 0.24, -0.02, 2.35), (0.075, 0.42, 1.00), MAT["gold"], 0.025)

cylinder("GS | Pommel Neck", (0, 0, 1.60), 0.27, 0.20, MAT["gold"], vertices=8)
ico("GS | Pommel Skull", (0, -0.04, 1.39), (0.40, 0.33, 0.39), MAT["black_metal"], 1)
ico("GS | Pommel Core", (0, -0.34, 1.40), (0.17, 0.09, 0.18), MAT["violet"], 1)

for sx in (-1, 1):
    beam("GS | Pommel Horn", (sx * 0.22, -0.03, 1.48), (sx * 0.45, -0.03, 1.73), 0.13, 0.15, MAT["gold"])

# ============================================================
# 6. FLOATING SHATTERED ROCK HALO (FIXED: Now Horizontal)
# ============================================================
for i in range(ROCK_COUNT):
    angle = (math.tau * i / ROCK_COUNT) + random.uniform(-0.08, 0.08)
    radius = random.uniform(1.65, 2.30)

    # X and Y make the horizontal circle, Z gives slight height variation
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius
    z = 5.45 + random.uniform(-0.5, 0.5)

    if 1.0 < angle < 1.55: continue
    if 3.8 < angle < 4.35: continue

    rock = cube("GS | Floating Halo Shard", (x, y, z),
        (random.uniform(0.20, 0.52), random.uniform(0.18, 0.45), random.uniform(0.22, 0.55)),
        random.choice([MAT["obsidian"], MAT["stone"], MAT["stone_light"], MAT["black_metal"]]), bevel=0.025)

    rock.rotation_euler = (random.uniform(-0.5, 0.5), random.uniform(-0.6, 0.6), random.uniform(-0.6, 0.6))

    if i % 4 == 0:
        ico("GS | Halo Energy Fragment", (x, y, z + 0.20), (0.07, 0.05, 0.09), MAT["crimson"], 1)

# ============================================================
# 7. ENERGY RINGS (FIXED: Now Horizontal around Z axis)
# ============================================================
def make_ring(name, center, radius, thickness, mat, start_angle=0.0, end_angle=math.tau, segments=36):
    cx, cy, cz = center
    for i in range(segments):
        a1 = start_angle + (end_angle - start_angle) * i / segments
        a2 = start_angle + (end_angle - start_angle) * (i + 1) / segments
        p1 = (cx + math.cos(a1) * radius, cy + math.sin(a1) * radius, cz)
        p2 = (cx + math.cos(a2) * radius, cy + math.sin(a2) * radius, cz)
        beam(name, p1, p2, thickness, thickness, mat)

make_ring("GS | Lower Crimson Energy Ring", (0, 0, 5.15), 1.95, 0.055, MAT["crimson"], 0.10, 5.25, 36)
make_ring("GS | Upper Violet Energy Ring", (0, 0, 5.50), 2.30, 0.045, MAT["violet"], 0.55, 5.90, 32)

for i in range(8):
    angle = math.tau * i / 8
    x = math.cos(angle) * 2.25
    y = math.sin(angle) * 1.60
    z = 5.30 + random.uniform(-0.3, 0.3)

    plate = cube("GS | Floating Rune Plate", (x, y, z), (0.23, 0.38, 0.12), MAT["black_metal"], 0.025)
    plate.rotation_euler[2] = -angle # Rotate to face center
    ico("GS | Rune Plate Jewel", (x, y, z + 0.075), (0.07, 0.11, 0.045), MAT["gold_light"], 1)

# ============================================================
# 8. VOLCANIC BASE ROCKS (FIXED: Flat on platform)
# ============================================================
for i in range(BASE_ROCK_COUNT):
    x = random.uniform(-3.7, 3.7)
    y = random.uniform(-2.0, 2.0)
    
    if abs(x) < 0.75 and abs(y) < 0.70: continue

    size_x = random.uniform(0.15, 0.55)
    size_y = random.uniform(0.12, 0.35)
    size_z = random.uniform(0.15, 0.50)
    z = -0.18 + size_z * 0.35

    rock = cube("GS | Basalt Debris", (x, y, z), (size_x, size_y, size_z),
        random.choice([MAT["stone"], MAT["stone_light"], MAT["obsidian"]]), 0.02)
    rock.rotation_euler = (random.uniform(-0.15, 0.15), random.uniform(-0.15, 0.15), random.uniform(-0.6, 0.6))

for i in range(12):
    sx = random.choice([-1, 1])
    x = sx * random.uniform(2.4, 3.6)
    y = random.uniform(-1.5, 1.8)
    z = random.uniform(-0.05, 0.35)

    rock = ico("GS | Large Volcanic Fragment", (x, y, z),
        (random.uniform(0.25, 0.55), random.uniform(0.20, 0.45), random.uniform(0.30, 0.60)), MAT["stone"], subdivisions=1)
    rock.rotation_euler = (random.uniform(-0.8, 0.8), random.uniform(-0.8, 0.8), random.uniform(-0.4, 0.4))

# ============================================================
# 9. LAVA FISSURES (FIXED: On the flat ground)
# ============================================================
lava_paths = [
    [(-3.2, -1.4), (-2.5, -1.1), (-1.8, -1.5), (-1.2, -1.8)],
    [(3.2, 1.4), (2.5, 1.1), (1.8, 1.5), (1.2, 1.8)],
    [(-3.1, 1.5), (-2.5, 1.1), (-2.0, 1.4)],
    [(3.0, -1.5), (2.5, -1.0), (2.0, -1.4)],
]
for path in lava_paths:
    for i in range(len(path) - 1):
        x1, y1 = path[i]
        x2, y2 = path[i + 1]
        beam("GS | Molten Base Crack", (x1, y1, -0.255), (x2, y2, -0.255), 0.075, 0.035, MAT["lava"])

# ============================================================
# 10. CRYSTAL SPIRES
# ============================================================
for i in range(10):
    angle = math.tau * i / 10 + random.uniform(-0.25, 0.25)
    radius = random.uniform(2.8, 3.65)
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius * 0.55
    height = random.uniform(0.30, 0.90)

    beam("GS | Crimson Crystal Spire", (x, y, -0.15), (x + random.uniform(-0.10, 0.10), y + random.uniform(-0.10, 0.10), -0.15 + height),
        random.uniform(0.10, 0.20), random.uniform(0.10, 0.20), MAT["crystal"])

# ============================================================
# 11. SOULFIRE PARTICLES
# ============================================================
for i in range(PARTICLE_COUNT):
    x = random.uniform(-2.6, 2.6)
    y = random.uniform(-2.6, 2.6)
    z = random.uniform(2.0, 8.2)

    if i % 3 == 0:
        angle = random.uniform(0, math.tau)
        radius = random.uniform(1.6, 2.5)
        x = math.cos(angle) * radius
        y = math.sin(angle) * radius * 0.75
        z = 5.3 + random.uniform(-1.5, 1.5)

    size = random.uniform(0.025, 0.075)
    ico("GS | Floating Soulfire", (x, y, z), (size, size, size),
        random.choice([MAT["crimson"], MAT["violet"], MAT["gold_light"]]), 1)

# ============================================================
# 12. ORBITING ENERGY SHARDS
# ============================================================
for i in range(12):
    angle = math.tau * i / 12
    radius = random.uniform(1.45, 1.90)
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius
    z = 5.35

    shard = beam("GS | Orbiting Energy Shard", (x, y, z), (x + 0.12, y + 0.12, z + 0.20), 0.09, 0.10, MAT["violet"] if i % 2 == 0 else MAT["crimson"])

# ============================================================
# 13. SMALL GOLD SIGILS ON THE PLATFORM
# ============================================================
for i in range(8):
    angle = math.tau * i / 8
    x = math.cos(angle) * 2.95
    y = math.sin(angle) * 1.85
    ico("GS | Platform Sigil", (x, y, -0.245), (0.09, 0.09, 0.045), MAT["gold_light"], 1)

# ============================================================
# 14. LIGHTING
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

area_light("GS | Key Light", (4.5, -7.5, 10.0), 1600, (0.78, 0.84, 1.0), 7.0, (0, 0, 5))
area_light("GS | Crimson Rim Light", (-5.0, 3.5, 6.5), 1900, (1.0, 0.035, 0.08), 5.0, (0, 0, 5))
area_light("GS | Violet Back Light", (3.0, 4.5, -5.0), 2100, (0.20, 0.08, 1.0), 4.0, (0, 0, 5))
area_light("GS | Warm Metal Fill", (-4.0, -4.0, -2.0), 850, (1.0, 0.38, 0.12), 5.0, (0, 0, 5))

# ============================================================
# 15. CAMERA (Fixed: Perfect Angle)
# ============================================================
bpy.ops.object.camera_add(location=(12.5, -15.5, 10.0))
camera = bpy.context.object
camera.name = "GS | Cinematic Camera"
target = Vector((0, 0, 5.0))
direction = target - camera.location
camera.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
camera.data.type = "ORTHO"
camera.data.ortho_scale = 14.5
camera.data.lens = 52
scene.camera = camera
move_to_collection(camera)

# ============================================================
# 16. WORLD AND RENDER SETTINGS
# ============================================================
world = bpy.data.worlds.new("GS | Abyssal Void") if not scene.world else scene.world
scene.world = world
world.use_nodes = True
bg = world.node_tree.nodes.get("Background")
if bg:
    bg.inputs["Color"].default_value = (0.006, 0.004, 0.018, 1.0)
    bg.inputs["Strength"].default_value = 0.25

available_engines = {item.identifier for item in scene.render.bl_rna.properties["engine"].enum_items}
for engine in ("BLENDER_EEVEE_NEXT", "BLENDER_EEVEE", "BLENDER_WORKBENCH"):
    if engine in available_engines:
        scene.render.engine = engine
        break

scene.render.resolution_x = 1200
scene.render.resolution_y = 1200
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = "PNG"
scene.render.film_transparent = False

try:
    scene.eevee.use_gtao = True
    scene.eevee.gtao_distance = 3
    scene.eevee.gtao_factor = 1.25
except Exception: pass

try:
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"
except Exception: pass

print("=" * 60)
print("GODSLAYER — FIXED AXES VERSION")
print("=" * 60)