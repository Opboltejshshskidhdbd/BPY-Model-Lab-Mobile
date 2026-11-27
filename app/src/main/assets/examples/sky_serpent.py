import bpy
import math
import random
from mathutils import Vector

# ============================================================
# SKY SERPENT — THE DEVOURER OF HEAVENS (FIXED Z-UP)
# Blender 5.3 | Procedural Voxel Fantasy Creature
# ============================================================

random.seed(89)

# ---------------- CONFIG ----------------
COLLECTION_NAME = "SKY_SERPENT"
BODY_SEGMENTS = 75
BODY_SCALES = True
CLOUD_COUNT = 55
PARTICLE_COUNT = 100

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

# ---------------- MATERIALS ----------------
def material(name, color, metallic=0, roughness=0.4, emission=None, strength=0):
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
    "body": material("SS | Celestial Azure", (0.025, 0.18, 0.38), 0.55, 0.27),
    "body_light": material("SS | Sapphire Scales", (0.035, 0.39, 0.68), 0.5, 0.25),
    "body_dark": material("SS | Deep Ocean Scales", (0.012, 0.065, 0.17), 0.4),
    "belly": material("SS | Pearl Underside", (0.55, 0.77, 0.86), 0.25),
    "gold": material("SS | Ancient Gold", (0.95, 0.55, 0.12), 0.8, 0.23),
    "gold_light": material("SS | Divine Gold Glow", (1, 0.78, 0.30), 0.6, 0.2, (1, 0.35, 0.03), 1),
    "cyan": material("SS | Celestial Energy", (0.02, 0.8, 1), 0.15, 0.2, (0.01, 0.65, 1), 4),
    "eye": material("SS | Ancient Eyes", (0.1, 0.9, 1), 0.1, 0.15, (0.02, 0.75, 1), 6),
    "horn": material("SS | Ivory Horns", (0.86, 0.85, 0.69), 0.35),
    "cloud": material("SS | Cloud White", (0.78, 0.87, 1), 0.05, 0.9),
    "cloud_shadow": material("SS | Cloud Shadows", (0.30, 0.46, 0.68), 0.05, 0.9),
    "stone": material("SS | Ancient Sky Stone", (0.20, 0.29, 0.39), 0.25),
    "stone_light": material("SS | Temple Highlights", (0.43, 0.57, 0.68), 0.3),
    "violet": material("SS | Void Particles", (0.25, 0.05, 1), 0.1, 0.2, (0.2, 0.03, 1), 3),
}

# ---------------- HELPERS ----------------
def cube(name, loc, size, mat, bevel=0):
    bpy.ops.mesh.primitive_cube_add(size=1, location=loc)
    o = bpy.context.object
    o.name = name
    o.dimensions = size
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    if mat:
        o.data.materials.append(mat)
    if bevel:
        b = o.modifiers.new("Voxel Edge Bevel", "BEVEL")
        b.width = bevel
        b.segments = 1
        o.modifiers.new("Weighted Normals", "WEIGHTED_NORMAL")
    return organize(o)

def ico(name, loc, scale, mat, subdivisions=1):
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=subdivisions, radius=1, location=loc)
    o = bpy.context.object
    o.name = name
    o.scale = scale
    if mat:
        o.data.materials.append(mat)
    return organize(o)

def beam(name, start, end, width, depth, mat):
    a = Vector(start)
    b = Vector(end)
    delta = b - a
    o = cube(name, (a + b) / 2, (width, depth, delta.length), mat)
    o.rotation_mode = "QUATERNION"
    o.rotation_quaternion = delta.to_track_quat("Z", "Y")
    return o

# ============================================================
# 1. FLOATING SKY ISLAND (FIXED: Z-UP)
# ============================================================
cube("SS | Island Foundation", (0, 0, -1.0), (6.8, 5.4, 1.0), M["stone"], 0.15)
cube("SS | Upper Island Platform", (0, 0, -0.42), (6.2, 4.9, 0.28), M["stone_light"], 0.08)

for i in range(28):
    x = random.uniform(-3.0, 3.0)
    y = random.uniform(-2.2, 2.2)
    z = random.uniform(-1.6, -0.8)
    o = ico("SS | Floating Island Rock", (x, y, z),
        (random.uniform(0.25, 0.65), random.uniform(0.25, 0.65), random.uniform(0.35, 0.9)), M["stone"], 1)
    o.rotation_euler[0] = random.uniform(-0.5, 0.5)

# ============================================================
# 2. ANCIENT SKY TEMPLE (FIXED: Z-UP)
# ============================================================
cube("SS | Temple Foundation", (0, 0, -0.05), (2.8, 2.2, 0.35), M["stone"], 0.06)
cube("SS | Temple Floor", (0, 0, 0.18), (2.5, 1.95, 0.18), M["gold"], 0.035)

for x in (-0.95, 0.95):
    for y in (-0.65, 0.65):
        cube("SS | Temple Column Base", (x, y, 0.55), (0.32, 0.32, 0.30), M["gold"], 0.025)
        cube("SS | Temple Column", (x, y, 1.05), (0.20, 0.20, 1.0), M["stone_light"], 0.025)
        cube("SS | Temple Column Capital", (x, y, 1.58), (0.34, 0.34, 0.15), M["gold"], 0.02)

cube("SS | Temple Roof Lower", (0, 0, 1.72), (3.2, 2.55, 0.22), M["body_dark"], 0.05)
cube("SS | Temple Roof Upper", (0, 0, 1.90), (2.65, 2.05, 0.18), M["gold"], 0.04)
cube("SS | Temple Roof Crown", (0, 0, 2.10), (1.45, 1.2, 0.20), M["stone_light"], 0.04)

for x in (-1.45, 1.45):
    for y in (-1.1, 1.1):
        beam("SS | Temple Roof Horn", (x, y, 1.75), (x * 1.2, y * 1.2, 2.05), 0.12, 0.12, M["gold"])

ico("SS | Temple Heart", (0, 0, 2.35), (0.22, 0.22, 0.42), M["cyan"], 2)

# ============================================================
# 3. SERPENT BODY PATH (FIXED: Z-UP HELIX)
# ============================================================
def serpent_path(t):
    angle = t * math.tau * 1.75 - 1.1
    radius = 2.25 - 0.48 * t

    x = math.cos(angle) * radius
    y = math.sin(angle) * radius * 0.78
    z = 0.5 + t * 4.5 + math.sin(angle * 1.4) * 0.30

    if t > 0.86:
        k = (t - 0.86) / 0.14
        x += k * 1.1
        y += k * 0.3
        z += k * 1.0

    return Vector((x, y, z))

def body_radius(t):
    return 0.14 + 0.35 * math.sin(math.pi * t) ** 0.65

for i in range(BODY_SEGMENTS):
    t = i / (BODY_SEGMENTS - 1)
    p = serpent_path(t)
    tangent = (serpent_path(min(1, t + 0.005)) - serpent_path(max(0, t - 0.005))).normalized()
    radius = body_radius(t)

    o = cube("SS | Serpent Body Segment", p, (radius * 1.75, radius * 1.45, radius * 1.85),
             M["body"] if i % 3 else M["body_light"], 0.025)
    o.rotation_mode = "QUATERNION"
    o.rotation_quaternion = tangent.to_track_quat("Z", "Y")

# ============================================================
# 4. BODY SCALES (FIXED ORIENTATION)
# ============================================================
if BODY_SCALES:
    for i in range(4, BODY_SEGMENTS - 5, 2):
        t = i / (BODY_SEGMENTS - 1)
        p = serpent_path(t)
        tangent = (serpent_path(min(1, t + 0.01)) - serpent_path(max(0, t - 0.01))).normalized()

        # Use Z as reference up for calculating sides
        ref_up = Vector((0, 0, 1))
        if abs(tangent.dot(ref_up)) > 0.99:
            ref_up = Vector((0, 1, 0))
        side = tangent.cross(ref_up).normalized()
        up = side.cross(tangent).normalized()
        r = body_radius(t)

        for j in range(5):
            angle = math.tau * j / 5
            direction = side * math.cos(angle) + up * math.sin(angle)
            scale_pos = p + direction * r * 0.75

            scale = cube("SS | Individual Voxel Scale", scale_pos, (r * 0.75, 0.10, r * 0.45),
                         M["body_light"] if j % 2 else M["body_dark"], 0.015)
            scale.rotation_mode = "QUATERNION"
            scale.rotation_quaternion = tangent.to_track_quat("Z", "Y")

# ============================================================
# 5. CELESTIAL SPINE SPIKES (FIXED: Pointing UP in Z)
# ============================================================
for i in range(7, BODY_SEGMENTS - 3, 3):
    t = i / (BODY_SEGMENTS - 1)
    p = serpent_path(t)
    r = body_radius(t)
    beam("SS | Azure Spine Spike", 
         (p.x, p.y, p.z + r * 0.55), 
         (p.x, p.y, p.z + r * 1.7),
         r * 0.42, r * 0.45, M["gold"] if i % 2 == 0 else M["body_light"])

# ============================================================
# 6. SERPENT BELLY PLATES (FIXED: Below in Z)
# ============================================================
for i in range(5, BODY_SEGMENTS - 4, 3):
    t = i / (BODY_SEGMENTS - 1)
    p = serpent_path(t)
    r = body_radius(t)
    cube("SS | Pearl Belly Plate", (p.x, p.y, p.z - r * 0.55), (r * 1.0, r * 0.55, 0.10), M["belly"], 0.025)

# ============================================================
# 7. DRAGON HEAD (FIXED: Z-UP POSITIONING)
# ============================================================
head = serpent_path(1.0)
ico("SS | Serpent Skull", head, (0.85, 0.62, 0.68), M["body"], 2)

for sx in (-1, 1):
    cube("SS | Brow Armor", (head.x + sx * 0.38, head.y, head.z + 0.30), (0.42, 0.35, 0.20), M["body_light"], 0.045)

cube("SS | Long Dragon Snout", (head.x + 0.82, head.y, head.z - 0.13), (0.95, 0.55, 0.42), M["body_light"], 0.07)
cube("SS | Lower Jaw", (head.x + 0.78, head.y, head.z - 0.40), (0.85, 0.48, 0.20), M["belly"], 0.035)
cube("SS | Mouth Shadow", (head.x + 0.83, head.y, head.z - 0.31), (0.72, 0.49, 0.055), M["body_dark"])

for sx in (-1, 1):
    ico("SS | Dragon Nostril", (head.x + 1.12, head.y + sx * 0.20, head.z + 0.04), (0.08, 0.055, 0.055), M["body_dark"], 1)

for sx in (-1, 1):
    ico("SS | Glowing Eye Socket", (head.x + 0.15, head.y + sx * 0.49, head.z + 0.29), (0.21, 0.10, 0.17), M["body_dark"], 2)
    ico("SS | Celestial Eye", (head.x + 0.19, head.y + sx * 0.565, head.z + 0.30), (0.12, 0.065, 0.12), M["eye"], 2)
    ico("SS | Eye Pupil", (head.x + 0.21, head.y + sx * 0.615, head.z + 0.30), (0.035, 0.025, 0.08), M["body_dark"], 1)

# ============================================================
# 8. GRAND HORNS (FIXED)
# ============================================================
for sx in (-1, 1):
    beam("SS | Main Ivory Horn", (head.x - 0.20, head.y + sx * 0.38, head.z + 0.42), 
         (head.x - 0.75, head.y + sx * 0.78, head.z + 1.25), 0.25, 0.25, M["horn"])
    beam("SS | Horn Tip", (head.x - 0.75, head.y + sx * 0.78, head.z + 1.25), 
         (head.x - 0.95, head.y + sx * 0.95, head.z + 1.70), 0.12, 0.12, M["gold_light"])
    beam("SS | Celestial Whisker", (head.x + 0.45, head.y + sx * 0.38, head.z - 0.08), 
         (head.x + 1.20, head.y + sx * 1.15, head.z + 0.20), 0.07, 0.07, M["gold"])
    beam("SS | Whisker Tip", (head.x + 1.20, head.y + sx * 1.15, head.z + 0.20), 
         (head.x + 1.45, head.y + sx * 1.35, head.z + 0.45), 0.045, 0.045, M["body_light"])

for i in range(3):
    x = head.x - 0.35 - i * 0.30
    beam("SS | Crown Spike", (x, head.y, head.z + 0.48), (x - 0.15, head.y, head.z + 0.95), 0.16, 0.16, M["gold"])

for sx in (-1, 1):
    for xoff in (0.65, 1.0):
        beam("SS | Ivory Fang", (head.x + xoff, head.y + sx * 0.16, head.z - 0.27), 
             (head.x + xoff + 0.05, head.y + sx * 0.16, head.z - 0.58), 0.085, 0.085, M["horn"])

# ============================================================
# 9. CLOUD KINGDOM (FIXED: Z-UP)
# ============================================================
for i in range(CLOUD_COUNT):
    angle = random.uniform(0, math.tau)
    radius = random.uniform(3.5, 5.5)
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius * 0.7
    z = random.uniform(-0.3, 2.3)
    size = random.uniform(0.45, 1.15)
    ico("SS | Giant Voxel Cloud", (x, y, z), (size, size * random.uniform(0.8, 1.5), size * 0.55), 
        M["cloud"] if i % 3 else M["cloud_shadow"], 1)

for i in range(30):
    x = random.uniform(-5.0, 5.0)
    y = random.uniform(-4.0, 4.0)
    z = random.uniform(-0.5, 1.8)
    cube("SS | Block Cloud Fragment", (x, y, z), (random.uniform(0.25, 0.65), random.uniform(0.25, 0.65), random.uniform(0.20, 0.40)), M["cloud"], 0.06)

# ============================================================
# 10. CELESTIAL FLOATING RINGS (FIXED: Horizontal)
# ============================================================
def ring(name, center, radius, mat, segments=36, thickness=0.055):
    cx, cy, cz = center
    for i in range(segments):
        a = math.tau * i / segments
        b = math.tau * (i + 1) / segments
        p1 = (cx + math.cos(a) * radius, cy + math.sin(a) * radius, cz)
        p2 = (cx + math.cos(b) * radius, cy + math.sin(b) * radius, cz)
        beam(name, p1, p2, thickness, thickness, mat)

ring("SS | Golden Celestial Ring", (0, 0, 3.4), 3.7, M["gold"], 48)
ring("SS | Cyan Energy Ring", (0, 0, 4.0), 4.2, M["cyan"], 48, 0.04)

for i in range(12):
    angle = math.tau * i / 12
    x = math.cos(angle) * 4.0
    y = math.sin(angle) * 4.0
    cube("SS | Floating Ring Fragment", (x, y, 3.7 + random.uniform(-0.25, 0.25)), (0.20, 0.38, 0.15), M["gold"], 0.025)

# ============================================================
# 11. ENERGY PARTICLES
# ============================================================
for i in range(PARTICLE_COUNT):
    x = random.uniform(-5.5, 5.5)
    y = random.uniform(-4.5, 4.5)
    z = random.uniform(0.0, 7.0)
    size = random.uniform(0.025, 0.085)
    ico("SS | Celestial Particle", (x, y, z), (size, size, size), random.choice([M["cyan"], M["gold_light"], M["violet"]]), 1)

# ============================================================
# 12. TEMPLE LANTERNS
# ============================================================
for x in (-1.55, 1.55):
    for y in (-1.3, 1.3):
        cube("SS | Floating Temple Lantern", (x, y, 0.7), (0.20, 0.20, 0.40), M["gold"], 0.025)
        ico("SS | Lantern Glow", (x, y, 0.72), (0.11, 0.11, 0.16), M["cyan"], 1)

# ============================================================
# 13. LIGHTING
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

area_light("SS | Main Sky Light", (5, -7, 10), 1800, (0.55, 0.8, 1.0), 7, (0, 0, 3))
area_light("SS | Blue Rim Light", (-6, 5, 4), 2200, (0.02, 0.35, 1.0), 5, (0, 0, 3))
area_light("SS | Golden Temple Light", (3, 6, -5), 1600, (1.0, 0.48, 0.12), 4, (0, 0, 2))
area_light("SS | Front Fill", (0, -4, -8), 900, (0.4, 0.7, 1.0), 6, (0, 0, 3))

# ============================================================
# 14. CAMERA
# ============================================================
bpy.ops.object.camera_add(location=(14, -18, 12))
camera = bpy.context.object
camera.name = "SS | Cinematic Camera"
target = Vector((0, 0, 3.1))
direction = target - camera.location
camera.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
camera.data.type = "ORTHO"
camera.data.ortho_scale = 16.5
bpy.context.scene.camera = camera
organize(camera)

# ============================================================
# 15. WORLD AND RENDER SETTINGS
# ============================================================
scene = bpy.context.scene
world = bpy.data.worlds.new("SS | Heavenly Atmosphere") if not scene.world else scene.world
scene.world = world
world.use_nodes = True
background = world.node_tree.nodes.get("Background")
if background:
    background.inputs["Color"].default_value = (0.008, 0.025, 0.075, 1)
    background.inputs["Strength"].default_value = 0.35

engines = {item.identifier for item in scene.render.bl_rna.properties["engine"].enum_items}
for engine in ("BLENDER_EEVEE_NEXT", "BLENDER_EEVEE", "BLENDER_WORKBENCH"):
    if engine in engines:
        scene.render.engine = engine
        break

scene.render.resolution_x = 1200
scene.render.resolution_y = 1200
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
    print("Optional compositor skipped:", e)

bpy.ops.object.select_all(action="DESELECT")
camera.select_set(True)
bpy.context.view_layer.objects.active = camera

print("SKY SERPENT GENERATED SUCCESSFULLY (AXES FIXED)")