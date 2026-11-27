import bpy
import math
import random
from mathutils import Vector

# ============================================================
# SKY TEMPLE — CELESTIAL SHRINE (FIXED AXES & TREES)
# Blender 5.3 | Procedural voxel-style fantasy environment
# ============================================================

random.seed(37)

# ---------------------- CONFIGURATION -----------------------
CFG = {
    "NAME": "SKY_TEMPLE",
    "VOXEL": 0.65,
    "ISLAND_RADIUS_X": 13.0,
    "ISLAND_RADIUS_Y": 10.0,
    "MAX_TERRAIN_BLOCKS": 1500,
    "TREE_COUNT": 5,
    "FLOATING_ROCKS": 22,
    "PARTICLES": 75,
    "RENDER_RESOLUTION": 1000,
}

V = CFG["VOXEL"]
BLOCK_LIMIT = CFG["MAX_TERRAIN_BLOCKS"]

# ---------------------- SAFE CLEANUP -----------------------
old = bpy.data.collections.get(CFG["NAME"])
if old:
    for obj in list(old.objects):
        bpy.data.objects.remove(obj, do_unlink=True)
    bpy.data.collections.remove(old)

scene = bpy.context.scene
collection = bpy.data.collections.new(CFG["NAME"])
scene.collection.children.link(collection)

# ---------------------- MATERIALS --------------------------
def make_mat(name, color, metallic=0.0, roughness=0.8, emission=0.0):
    mat = bpy.data.materials.get(name)
    if mat is None:
        mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*color, 1.0)
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    if bsdf:
        bsdf.inputs["Base Color"].default_value = (*color, 1.0)
        bsdf.inputs["Metallic"].default_value = metallic
        bsdf.inputs["Roughness"].default_value = roughness
        if emission > 0:
            emission_color = bsdf.inputs.get("Emission Color")
            if emission_color:
                emission_color.default_value = (*color, 1.0)
            emission_strength = bsdf.inputs.get("Emission Strength")
            if emission_strength:
                emission_strength.default_value = emission
    return mat

GRASS = [
    make_mat("Grass | Emerald", (0.13, 0.36, 0.20)),
    make_mat("Grass | Jade", (0.20, 0.46, 0.24)),
    make_mat("Grass | Moss", (0.29, 0.43, 0.20)),
]

DIRT = [
    make_mat("Earth | Deep Brown", (0.22, 0.12, 0.075)),
    make_mat("Earth | Warm Brown", (0.34, 0.20, 0.12)),
    make_mat("Earth | Ochre", (0.43, 0.28, 0.16)),
]

STONE = [
    make_mat("Stone | Slate", (0.20, 0.25, 0.33)),
    make_mat("Stone | Blue Gray", (0.28, 0.35, 0.44)),
    make_mat("Stone | Light", (0.43, 0.48, 0.52)),
]

WOOD = make_mat("Temple | Dark Wood", (0.18, 0.075, 0.055))
WOOD_LIGHT = make_mat("Temple | Cedar", (0.40, 0.17, 0.09))
ROOF = make_mat("Roof | Deep Vermilion", (0.40, 0.055, 0.045))
ROOF_LIGHT = make_mat("Roof | Scarlet Edge", (0.68, 0.12, 0.075))
GOLD = make_mat("Ornament | Antique Gold", (0.85, 0.52, 0.13), 0.55, 0.35)
IVORY = make_mat("Stone | Ivory", (0.83, 0.76, 0.60))
WATER = make_mat("Magic | Turquoise", (0.035, 0.58, 0.68), 0.25, 0.25, 1.8)
LANTERN = make_mat("Lantern | Warm Light", (1.0, 0.37, 0.075), 0.0, 0.4, 3.0)
PINK = make_mat("Blossom | Pink", (1.0, 0.25, 0.48), 0.0, 0.65, 0.15)
PINK_LIGHT = make_mat("Blossom | Pale Pink", (1.0, 0.58, 0.70))
LEAF = make_mat("Tree | Dark Leaves", (0.12, 0.32, 0.20))
DARK = make_mat("Shadow | Obsidian", (0.055, 0.075, 0.12))
CLOUD = make_mat("Cloud | Moonlit", (0.67, 0.78, 0.88))
STAR = make_mat("Particles | Starlight", (0.40, 0.85, 1.0), 0.1, 0.3, 2.0)

# ---------------------- GEOMETRY HELPERS -------------------
def move_to_collection(obj):
    for col in list(obj.users_collection):
        col.objects.unlink(obj)
    collection.objects.link(obj)
    return obj

def cube(name, loc, scale, mat, bevel=0.0):
    bpy.ops.mesh.primitive_cube_add(size=1, location=loc)
    obj = move_to_collection(bpy.context.object)
    obj.name = name
    obj.dimensions = scale
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    if mat:
        obj.data.materials.append(mat)
    if bevel > 0:
        mod = obj.modifiers.new("Small crafted edges", "BEVEL")
        mod.width = min(bevel, min(scale) * 0.15)
        mod.segments = 1
        obj.modifiers.new("Weighted corner normals", "WEIGHTED_NORMAL")
    return obj

def ico(name, loc, scale, mat, subdivisions=1):
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=subdivisions, radius=1, location=loc)
    obj = move_to_collection(bpy.context.object)
    obj.name = name
    obj.scale = scale
    if mat:
        obj.data.materials.append(mat)
    return obj

def cylinder(name, loc, radius, depth, mat, vertices=8, direction=None):
    bpy.ops.mesh.primitive_cylinder_add(vertices=vertices, radius=radius, depth=depth, location=loc)
    obj = move_to_collection(bpy.context.object)
    obj.name = name
    if direction:
        obj.rotation_mode = "QUATERNION"
        obj.rotation_quaternion = Vector((0, 0, 1)).rotation_difference(Vector(direction).normalized())
    if mat:
        obj.data.materials.append(mat)
    return obj

def beam(name, a, b, width, mat, bevel=0.0):
    a = Vector(a)
    b = Vector(b)
    mid = (a + b) * 0.5
    delta = b - a
    obj = cube(name, mid, (width, width, delta.length), mat, bevel)
    obj.rotation_mode = "QUATERNION"
    obj.rotation_quaternion = Vector((0, 0, 1)).rotation_difference(delta.normalized())
    return obj

def voxel(name, loc, size, mat):
    return cube(name, loc, (size, size, size), mat)

# ---------------------- FLOATING ISLAND --------------------
# FIXED: Now flat on X-Y plane, Z is height.
terrain_blocks = 0
cell = V

for ix in range(-20, 21):
    for iy in range(-16, 17):
        x = ix * cell
        y = iy * cell
        
        angle = math.atan2(y, x)
        boundary_noise = (1.0 + 0.065 * math.sin(angle * 5.0 + 0.7) + 0.045 * math.sin(angle * 9.0))
        nx = x / CFG["ISLAND_RADIUS_X"]
        ny = y / CFG["ISLAND_RADIUS_Y"]
        distance = math.sqrt(nx * nx + ny * ny)

        if distance > boundary_noise: continue
        if terrain_blocks >= BLOCK_LIMIT: break

        # Upper grassy surface
        voxel("Island | Grass Block", (x, y, -0.05 + random.uniform(-0.035, 0.035)), cell, random.choice(GRASS))
        terrain_blocks += 1

        # Soil strata
        for layer in range(1, 4):
            if random.random() < 0.12 and layer > 1: continue
            voxel("Island | Soil Stratum", (x, y, -layer * cell), cell, random.choice(DIRT))
            terrain_blocks += 1

        # Underside rock taper
        taper = max(0.0, 1.0 - distance)
        for layer in range(4, 9):
            layer_radius = max(0.08, taper - (layer - 4) * 0.115)
            if distance > layer_radius: continue
            if random.random() < 0.15: continue

            voxel("Island | Rocky Underside", (x + random.uniform(-0.08, 0.08), y, -layer * cell), cell, random.choice(STONE))
            terrain_blocks += 1

        if terrain_blocks >= BLOCK_LIMIT: break
    if terrain_blocks >= BLOCK_LIMIT: break

# Hanging rocks
for i in range(17):
    x = random.uniform(-9, 9)
    y = random.uniform(-7, 7)
    z = random.uniform(-5.8, -3.4)
    size = random.uniform(0.65, 1.5)

    rock = ico("Island | Hanging Rock", (x, y, z), (size, size * 1.8, size * 0.8), random.choice(STONE), 1)
    rock.rotation_euler[0] = random.uniform(-0.3, 0.3)

# ---------------------- TEMPLE FOUNDATION -------------------
cube("Shrine | Foundation", (0, 0, 0.30), (7.4, 6.4, 0.60), STONE[0], 0.06)
cube("Shrine | Lower Gold Trim", (0, 0, 0.63), (7.15, 6.15, 0.12), GOLD)
cube("Shrine | Stone Platform", (0, 0, 0.83), (6.8, 5.8, 0.32), IVORY, 0.05)
cube("Shrine | Floor", (0, 0, 1.02), (6.35, 5.35, 0.12), WOOD_LIGHT)

# ---------------------- PAGODA BODY ------------------------
pillar_z = 2.55
for x in (-2.15, 2.15):
    for y in (-1.65, 1.65):
        cube("Shrine | Timber Pillar", (x, y, pillar_z), (0.30, 0.30, 2.85), WOOD, 0.035)
        cube("Shrine | Pillar Gold Foot", (x, y, 1.35), (0.40, 0.40, 0.12), GOLD)

cube("Shrine | Rear Wall", (0, 1.68, pillar_z), (4.2, 0.20, 2.6), WOOD)
for x in (-2.05, 2.05):
    cube("Shrine | Side Wall", (x, 0, pillar_z), (0.18, 3.3, 2.6), WOOD_LIGHT)

cube("Shrine | Main Door", (0, -1.70, 2.2), (1.55, 0.12, 2.15), WOOD)
cube("Shrine | Door Center", (0, -1.78, 2.25), (0.09, 0.035, 1.7), GOLD)
for x in (-0.48, 0.48):
    cube("Shrine | Door Plank", (x, -1.78, 2.25), (0.045, 0.04, 1.75), WOOD_LIGHT)

for i in range(3):
    cube("Shrine | Entrance Step", (0, -2.15 - i * 0.42, 0.95 + i * 0.12), (2.2, 0.55, 0.16), STONE[1], 0.025)

# ---------------------- PAGODA ROOFS -----------------------
def roof_tier(name, center_y, base_z, width, depth):
    cube(name + " | Main Roof", (0, center_y, base_z), (width, depth, 0.32), ROOF, 0.025)
    cube(name + " | Front Eave", (0, center_y - depth * 0.5 + 0.08, base_z - 0.20), (width + 0.40, 0.24, 0.13), ROOF_LIGHT)
    cube(name + " | Rear Eave", (0, center_y + depth * 0.5 - 0.08, base_z - 0.20), (width + 0.40, 0.24, 0.13), ROOF_LIGHT)

    for side in (-1, 1):
        cube(name + " | Side Eave", (side * (width * 0.5 - 0.04), center_y, base_z - 0.20), (0.24, depth + 0.36, 0.13), ROOF_LIGHT)

    for sx in (-1, 1):
        for sy in (-1, 1):
            x = sx * width * 0.5
            y = center_y + sy * depth * 0.5
            beam(name + " | Curved Corner", (x * 0.68, y * 0.92, base_z - 0.06), (x * 1.13, y * 1.08, base_z + 0.22), 0.20, ROOF_LIGHT, 0.02)
            ico(name + " | Corner Ornament", (x * 1.13, y * 1.08, base_z + 0.22), (0.13, 0.13, 0.13), GOLD, 1)

    for i in range(1, 5):
        x = -width * 0.42 + i * width * 0.168
        cube(name + " | Roof Rib", (x, center_y, base_z + 0.17), (0.045, depth * 0.84, 0.055), ROOF_LIGHT)

    cube(name + " | Ridge", (0, center_y, base_z + 0.22), (width * 0.72, 0.18, 0.12), GOLD)
    for x in (-width * 0.32, width * 0.32):
        ico(name + " | Ridge Jewel", (x, center_y, base_z + 0.30), (0.11, 0.11, 0.13), IVORY, 1)

roof_tier("Pagoda | Main Tier", 0.0, 4.15, 7.0, 6.0)

cube("Pagoda | Upper Timber Chamber", (0, 0.25, 5.0), (3.0, 2.65, 1.65), WOOD)
for x in (-1.0, 0, 1.0):
    cube("Pagoda | Upper Window", (x, -1.10, 5.0), (0.46, 0.055, 0.68), LANTERN)

roof_tier("Pagoda | Second Tier", 0.25, 5.85, 5.1, 4.7)

cube("Pagoda | Crown Chamber", (0, 0.35, 6.65), (1.9, 1.7, 1.1), WOOD_LIGHT)
roof_tier("Pagoda | Crown Roof", 0.35, 7.35, 3.6, 3.2)

cylinder("Pagoda | Golden Spire", (0, 0.35, 8.65), 0.09, 2.1, GOLD, 8)
for i in range(5):
    cylinder("Pagoda | Spire Ring", (0, 0.35, 7.9 + i * 0.28), 0.42 - i * 0.065, 0.09, GOLD, 8)
ico("Pagoda | Spire Jewel", (0, 0.35, 9.78), (0.20, 0.20, 0.28), GOLD, 1)

# ---------------------- WALKWAYS & BRIDGES -----------------
for i in range(9):
    y = -3.4 - i * 0.55
    cube("Path | Stone Tile", (0, y, 0.12), (2.25, 0.49, 0.20), STONE[(i + 1) % len(STONE)], 0.025)

for side in (-1, 1):
    for i in range(9):
        y = -3.4 - i * 0.55
        cube("Path | Rail Post", (side * 1.2, y, 0.38), (0.16, 0.16, 0.55), IVORY)

for side in (-1, 1):
    for i in range(5):
        x = side * (4.0 + i * 0.55)
        cube("Island | Side Bridge", (x, 0.5, -0.05), (0.52, 1.25, 0.18), STONE[1])

# ---------------------- UPGRADED CHERRY BLOSSOM TREES ----------------
def create_tree(x, y, height=4.0, seed=0):
    rng = random.Random(seed)
    
    # Thicker, stepped voxel trunk
    trunk_steps = int(height * 0.6 / 0.4)
    for i in range(trunk_steps):
        z = i * 0.4
        # Slight organic curve
        cx = x + math.sin(i * 0.5) * 0.1
        cy = y + math.cos(i * 0.5) * 0.1
        cube("Sakura | Trunk", (cx, cy, z), (0.45, 0.45, 0.42), WOOD)

    # Branches sticking out
    branches = [
        ((x, y, height * 0.4), (x - 1.2, y - 0.5, height * 0.7)),
        ((x, y, height * 0.5), (x + 1.3, y + 0.6, height * 0.8)),
        ((x, y, height * 0.6), (x + 0.4, y - 1.4, height * 0.95)),
        ((x, y, height * 0.55), (x - 0.8, y + 1.2, height * 0.85))
    ]
    for a, b in branches:
        beam("Sakura | Branch", a, b, 0.22, WOOD)

    # Dense voxel canopy (instead of random spheres)
    canopy_centers = [
        (x - 1.0, y - 0.4, height * 0.75),
        (x + 1.1, y + 0.5, height * 0.85),
        (x + 0.3, y - 1.2, height * 1.0),
        (x - 0.7, y + 1.0, height * 0.9),
        (x, y, height * 1.1), # Top center
        (x + 0.2, y + 0.2, height * 0.9) # Core
    ]

    for cx, cy, cz in canopy_centers:
        # Generate a tight cluster of blocks
        for _ in range(25):
            ox = rng.uniform(-0.8, 0.8)
            oy = rng.uniform(-0.8, 0.8)
            oz = rng.uniform(-0.5, 0.5)
            
            # Don't place blocks too far from center
            if ox*ox + oy*oy > 0.8: continue
            
            # Randomly choose pink or some green leaves for contrast
            mat = rng.choice([PINK, PINK, PINK_LIGHT, LEAF, PINK])
            size = rng.uniform(0.35, 0.55)
            cube("Sakura | Canopy", (cx + ox, cy + oy, cz + oz), (size, size, size), mat)

tree_positions = [(-7.3, -4.6), (7.1, -4.5), (-8.1, 3.0), (7.8, 3.0), (-4.7, 6.1)]
for i, (x, y) in enumerate(tree_positions[:CFG["TREE_COUNT"]]):
    create_tree(x, y, random.uniform(3.5, 4.5), seed=100 + i)

# ---------------------- STONE LANTERNS ---------------------
def create_lantern(x, y, z=0.35):
    cube("Lantern | Foot", (x, y, z), (0.62, 0.62, 0.18), STONE[0])
    cube("Lantern | Stem", (x, y, z + 0.40), (0.25, 0.25, 0.65), IVORY)
    cube("Lantern | Light Housing", (x, y, z + 0.85), (0.62, 0.62, 0.55), WOOD)

    for dx, dy in [(0, -0.32), (0, 0.32), (-0.32, 0), (0.32, 0)]:
        if dx:
            dims = (0.035, 0.35, 0.31)
        else:
            dims = (0.35, 0.035, 0.31)
        cube("Lantern | Glowing Window", (x + dx, y + dy, z + 0.85), dims, LANTERN)

    cube("Lantern | Roof", (x, y, z + 1.18), (0.82, 0.82, 0.15), STONE[0])
    ico("Lantern | Finial", (x, y, z + 1.31), (0.11, 0.11, 0.16), GOLD, 1)

for x in (-1.7, 1.7):
    create_lantern(x, -3.9)
for x, y in [(-5.8, -3.0), (5.8, -3.0), (-6.1, 2.6), (6.1, 2.6)]:
    create_lantern(x, y, 0.25)

# ---------------------- MAGICAL WATERFALL -------------------
for i in range(7):
    z = -0.2 - i * 0.58
    x = 4.9 + i * 0.11
    y = 1.7
    cube("Magic | Waterfall Segment", (x, y, z), (0.50, 0.25, 0.72), WATER)
    if i % 2 == 0:
        ico("Magic | Water Droplet", (x + 0.34, y + 0.12, z - 0.10), (0.13, 0.13, 0.20), STAR, 1)

cube("Magic | Floating Pool", (5.6, 1.7, -4.4), (2.8, 2.2, 0.16), WATER)

# ---------------------- FLOATING ROCKS ---------------------
for i in range(CFG["FLOATING_ROCKS"]):
    angle = random.uniform(0, math.tau)
    radius = random.uniform(11.0, 16.0)
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius * 0.72
    z = random.uniform(-5.5, 2.0)
    size = random.uniform(0.55, 1.45)

    rock = ico("Sky | Floating Rock", (x, y, z), 
               (size * random.uniform(0.8, 1.4), size * random.uniform(0.7, 1.2), size * random.uniform(0.8, 1.5)), 
               random.choice(STONE), 1)
    rock.rotation_euler = (random.uniform(-0.3, 0.3), random.uniform(-0.4, 0.4), random.uniform(-0.4, 0.4))

    if i % 4 == 0:
        cube("Sky | Floating Grass", (x, y, z + size * 0.8), (size * 1.1, size * 1.1, 0.16), random.choice(GRASS))

# ---------------------- PARTICLES & CLOUDS -----------------
for i in range(CFG["PARTICLES"]):
    angle = random.uniform(0, math.tau)
    radius = random.uniform(4.5, 15.5)
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius * 0.75
    z = random.uniform(-1.5, 8.5)
    size = random.uniform(0.045, 0.13)
    ico("Sky | Magic Particle", (x, y, z), (size, size, size), random.choice([STAR, WATER, GOLD]), 1)

def create_cloud(x, y, z, size=1.0):
    offsets = [(-1.0, 0, 0), (-0.45, 0.25, 0), (0.15, 0.05, 0), (0.8, 0.25, 0), (1.35, -0.05, 0), (0.0, -0.2, 0.45)]
    for ox, oy, oz in offsets:
        cube("Sky | Cloud Voxel", (x + ox * size, y + oy * size, z + oz * size), 
             (size * 1.15, size * 0.9, size * 0.75), CLOUD)

create_cloud(-15, -1.8, -4, 1.25)
create_cloud(15, -2.6, 2, 1.45)
create_cloud(-12, 4.0, 8, 0.95)
create_cloud(12, 3.2, -8, 1.05)

# ---------------------- LIGHTING & CAMERA ------------------
world = scene.world
if world is None:
    world = bpy.data.worlds.new("Sky Temple World")
    scene.world = world
world.use_nodes = True
world.node_tree.nodes["Background"].inputs["Color"].default_value = (0.12, 0.19, 0.32, 1)
world.node_tree.nodes["Background"].inputs["Strength"].default_value = 0.35

def area_light(name, loc, target, power, color, size):
    data = bpy.data.lights.new(name, type="AREA")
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

area_light("Lighting | Main Sun", (4, -12, 16), (0, 0, 2), 2400, (1.0, 0.77, 0.57), 10)
area_light("Lighting | Cool Fill", (-12, -1, 9), (0, 0, 1), 1800, (0.36, 0.65, 1.0), 12)
area_light("Lighting | Back Rim", (1, 12, 11), (0, 0, 2), 2600, (0.65, 0.79, 1.0), 8)

bpy.ops.object.camera_add(location=(18, -22, 16))
camera = move_to_collection(bpy.context.object)
camera.name = "Sky Temple | Hero Camera"
target = Vector((0, 0, 4.0))
direction = target - camera.location
camera.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
camera.data.lens = 45
camera.data.dof.use_dof = False
scene.camera = camera

# ---------------------- RENDER SETTINGS --------------------
available_engines = {item.identifier for item in scene.render.bl_rna.properties["engine"].enum_items}
if "BLENDER_EEVEE_NEXT" in available_engines:
    scene.render.engine = "BLENDER_EEVEE_NEXT"
elif "BLENDER_EEVEE" in available_engines:
    scene.render.engine = "BLENDER_EEVEE"
elif "BLENDER_WORKBENCH" in available_engines:
    scene.render.engine = "BLENDER_WORKBENCH"

scene.render.resolution_x = CFG["RENDER_RESOLUTION"]
scene.render.resolution_y = CFG["RENDER_RESOLUTION"]
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = "PNG"
scene.render.film_transparent = False

try: scene.view_settings.view_transform = "AgX"
except Exception: pass
try: scene.view_settings.look = "AgX - Medium High Contrast"
except Exception: pass

try:
    scene.use_nodes = True
    tree = scene.node_tree
    if tree is not None:
        tree.nodes.clear()
        render_layers = tree.nodes.new("CompositorNodeRLayers")
        glare = tree.nodes.new("CompositorNodeGlare")
        composite = tree.nodes.new("CompositorNodeComposite")
        glare.glare_type = "FOG_GLOW"
        glare.quality = "MEDIUM"
        glare.threshold = 1.6
        tree.links.new(render_layers.outputs["Image"], glare.inputs["Image"])
        tree.links.new(glare.outputs["Image"], composite.inputs["Image"])
except Exception as err:
    print("Optional glow compositor unavailable:", err)

bpy.context.view_layer.objects.active = camera
bpy.ops.object.select_all(action="DESELECT")
for obj in collection.objects:
    obj.select_set(True)

print("SKY TEMPLE GENERATION COMPLETE (AXES & TREES FIXED)")