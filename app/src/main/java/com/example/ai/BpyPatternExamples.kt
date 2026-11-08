package com.example.ai

/**
 * Curated Pattern Examples extracted from the Example/ folder.
 * Injected into AI prompts to guide procedural model generation (Swords, Dragons, Serpents, Trees).
 */
object BpyPatternExamples {

    val EXAMPLE_SWORD = """
# PATTERN: Legendary Fantasy Weapon & Display Plinth (Godslayer)
# Demonstrates: octagonal plates, beam() oriented edges, circular distributions, layered PBR materials.
import bpy
import math
from mathutils import Vector

random.seed(73)

# 1. Display Platform
cube("Platform", (0, 0, -0.85), (8.8, 5.6, 0.65), MAT["ground"])
cube("Platform Trim", (0, 0, -0.56), (8.45, 5.25, 0.10), MAT["gold"])

# 2. Blade Assembly (stacked along Z)
# Use beam() for edge rails and spine
for sx in (-1, 1):
    beam("Edge Rail", (sx * 0.56, -0.22, 3.32), (sx * 0.56, -0.22, 8.05), 0.11, 0.075, MAT["edge"])

# 3. Floating Halo Shards (Horizontal circle around Z axis)
for i in range(32):
    angle = math.tau * i / 32
    x = math.cos(angle) * 2.0
    y = math.sin(angle) * 2.0
    z = 5.45 + math.sin(angle * 3) * 0.3
    rock = cube("Shard", (x, y, z), (0.35, 0.3, 0.4), MAT["obsidian"], bevel=0.025)
    rock.rotation_euler = (0.3, 0.4, angle)

# 4. Energy Rings (Horizontal in XY plane)
def make_ring(center_z, radius, mat):
    for i in range(36):
        a1 = math.tau * i / 36
        a2 = math.tau * (i + 1) / 36
        p1 = (math.cos(a1) * radius, math.sin(a1) * radius, center_z)
        p2 = (math.cos(a2) * radius, math.sin(a2) * radius, center_z)
        beam("RingSegment", p1, p2, 0.05, 0.05, mat)

make_ring(5.15, 1.95, MAT["crimson"])
    """.trimIndent()

    val EXAMPLE_DRAGON = """
# PATTERN: Skeletal Dragon & Volcanic Island (The Fallen Titan)
# Demonstrates: spine_path(t), rib loops, wing fingers, particle systems, jagged volcanic peaks.
import bpy
import math
from mathutils import Vector

random.seed(91)

# 1. Volcanic Terrain Base
for ix in range(-10, 11):
    for iy in range(-7, 8):
        x = ix * 0.85
        y = iy * 0.85
        d = math.sqrt((x / 9.0)**2 + (y / 6.5)**2)
        if d < 1.0:
            cube("Terrain", (x, y, -0.2), (0.85, 0.85, 0.65), STONE)

# 2. Spine Path (Laying flat on X-Y plane, Z is height)
def spine_point(t):
    x = -5.2 + 10.4 * t
    y = 0.8 + 1.0 * math.sin(t * math.pi * 1.35)
    z = 0.65 + 0.18 * math.sin(t * math.pi * 2)
    return Vector((x, y, z))

for i in range(24):
    t = i / 23.0
    p = spine_point(t)
    ico("Vertebra", p, (0.35, 0.45, 0.35), BONE, 1)
    if i % 2 == 0:
        beam("NeuralSpine", p, (p.x, p.y, p.z + 0.8), 0.15, 0.15, BONE_DARK)

# 3. Rib Cage Loops
for i in range(9):
    t = 0.25 + i * 0.057
    p = spine_point(t)
    for side in (-1, 1):
        start = (p.x, p.y + side * 0.18, p.z - 0.05)
        mid = (p.x - 0.22, p.y + side * 1.0, p.z + 0.75)
        end = (p.x + 0.22, p.y + side * 1.5, p.z + 0.16)
        beam("RibUpper", start, mid, 0.18, 0.18, BONE)
        beam("RibLower", mid, end, 0.15, 0.15, BONE_LIGHT)

# 4. Wing Assembly (attached to spine via beam + joint spheres)
for wx, wy in [(-1, -1), (1, 1)]:  # left/right wings
    # Base wing attachment at mid-back
    body_y = 3.0 * wy
    beam("Wing_Base", (0, body_y, 5.0), (2.0 * wx, body_y, 5.2), 0.12, 0.08, BONE)
    uv_sphere("Wing_Joint", (2.0 * wx, body_y, 5.2), radius=0.1, mat=BONE)
    # Wing membrane via beam segments
    for w_i in range(8):
        t_w = w_i / 7.0
        wing_x = 3.5 + t_w * 4.0
        wing_z = 4.5 + math.sin(t_w * math.pi) * 0.5
        beam(f"Wing_Mem_{wx}_{w_i}", (2.0 * wx, body_y, 5.2), (wing_x * wx, body_y + 1.2 * t_w, wing_z), 0.08, 0.08, BONE)
    # Wing finger spines
    for f_i in range(4):
        finger_angle = (f_i - 1.5) * 0.3
        fx = 5.0 * wx * math.cos(finger_angle)
        fy = body_y + 1.2
        fz = 5.4 + f_i * 0.2
        beam(f"Finger_{wx}_{f_i}", (2.0 * wx, body_y, 5.2), (fx, fy, fz), 0.05, 0.05, BONE)
        uv_sphere(f"FingerTip_{wx}_{f_i}", (fx, fy, fz), radius=0.05, mat=BONE_DARK)
    """.trimIndent()

    val EXAMPLE_SERPENT = """
# PATTERN: Sky Serpent & Temple (Celestial Creature)
# Demonstrates: helix path, scales via cross product, rings, clouds.
import bpy
import math
from mathutils import Vector

random.seed(89)

# 1. Sky Temple
cube("Foundation", (0, 0, -1.0), (6.8, 5.4, 1.0), STONE, 0.15)
cube("Floor", (0, 0, 0.18), (2.5, 1.95, 0.18), GOLD, 0.035)

# 2. Serpent Helix Path
def serpent_path(t):
    angle = t * math.tau * 1.75 - 1.1
    radius = 2.25 - 0.48 * t
    x = math.cos(angle) * radius
    y = math.sin(angle) * radius * 0.78
    z = 0.5 + t * 4.5 + math.sin(angle * 1.4) * 0.3
    return Vector((x, y, z))

for i in range(50):
    t = i / 49.0
    p = serpent_path(t)
    r = 0.14 + 0.35 * math.sin(math.pi * t)**0.65
    cube("BodySegment", p, (r * 1.75, r * 1.45, r * 1.85), BODY_MAT, 0.025)

# 3. Celestial Rings (Horizontal around Z)
for i in range(36):
    a1 = math.tau * i / 36
    a2 = math.tau * (i + 1) / 36
    p1 = (math.cos(a1) * 3.7, math.sin(a1) * 3.7, 3.4)
    p2 = (math.cos(a2) * 3.7, math.sin(a2) * 3.7, 3.4)
    beam("Ring", p1, p2, 0.05, 0.05, GOLD)
    """.trimIndent()

    val EXAMPLE_TREE = """
# PATTERN: World Tree & Floating Islands (Heart of Eternity)
# Demonstrates: trunk + roots + branches + canopy layers, crystals, waterfalls, orbital rings.
import bpy
import math
from mathutils import Vector

random.seed(2026)

# 1. Floating Island
cube("Island", (0, 0, -0.9), (11, 9, 1.1), STONE, 0.15)

# 2. Massive Trunk
cube("Trunk", (0, 0, 5.2), (2.1, 2.0, 10.7), BARK, 0.12)

# 3. Twisted Roots on Ground
for i in range(12):
    angle = math.tau * i / 12
    sx, sy = math.cos(angle), math.sin(angle)
    start = (sx * 0.65, sy * 0.65, 1.0)
    mid = (sx * 1.8, sy * 1.8, 0.4)
    end = (sx * 3.5, sy * 3.5, -0.15)
    beam("Root", start, mid, 0.75, 0.65, BARK)
    beam("RootTip", mid, end, 0.42, 0.38, BARK_DARK)

# 4. Canopy Voxel Clusters
canopy_centers = [(-3, 1, 10), (3, -1, 10.2), (0, 0, 13)]
for cx, cy, cz in canopy_centers:
    for i in range(25):
        x = cx + random.uniform(-1.5, 1.5)
        y = cy + random.uniform(-1.5, 1.5)
        z = cz + random.uniform(-1.1, 1.1)
        s = random.uniform(0.6, 1.2)
        cube("Leaf", (x, y, z), (s, s, s), LEAF, 0.06)

# 5. Golden Orbital Halo
for i in range(48):
    a1 = math.tau * i / 48
    a2 = math.tau * (i + 1) / 48
    p1 = (math.cos(a1) * 5.7, math.sin(a1) * 5.7, 11.0)
    p2 = (math.cos(a2) * 5.7, math.sin(a2) * 5.7, 11.0)
    beam("Halo", p1, p2, 0.055, 0.055, GOLD)
    """.trimIndent()

    val EXAMPLE_VEHICLE = """
# PATTERN: Low-Poly Vehicle (Car/Truck)
# Demonstrates: chassis + cabin + wheels via beam() connections, joint spheres at axles, Z-up ground alignment.
import bpy
import math
from mathutils import Vector

random.seed(42)

# Shared parametric chassis path
def chassis_point(t):
    # t from 0 (rear) to 1 (front)
    x = 0.0
    y = -1.2 + 2.4 * t
    z = 0.6 + 0.3 * math.sin(t * math.pi)  # slight curve
    return Vector((x, y, z))

# 1. CHASSIS (stacked along Z)
cube("Chassis_Base", (0, 0, 0.35), (1.2, 2.4, 0.3), MAT["body"])
cube("Chassis_Floor", (0, 0, 0.65), (1.1, 2.2, 0.1), MAT["chassis_dark"])

# 2. CABIN (connected via beam to chassis)
cube("Cabin_Base", (0, -0.4, 1.25), (1.0, 1.0, 0.4), MAT["body"])
# Cabin pillars (beam from chassis to cabin roof)
for sy in (-0.5, 0.5):
    beam("Pillar_FL", chassis_point(0.1), (0, -0.4 + sy * 0.5, 1.45), 0.05, 0.05, MAT["pillar"])
    beam("Pillar_RL", chassis_point(0.9), (0, -0.4 + sy * 0.5, 1.45), 0.05, 0.05, MAT["pillar"])

# Cabin roof
cube("Cabin_Roof", (0, -0.4, 1.65), (1.0, 1.0, 0.1), MAT["roof"])

# 3. WHEELS WITH AXLES (beam connections + joint spheres)
# Wheel positions share parametric base
wheel_params = [
    (1,  1),   # front right
    (-1, 1),   # front left
    (1,  -1),  # rear right
    (-1, -1),  # rear left
]
for sx, sy in wheel_params:
    # Wheel center - attached to chassis via beam axle
    y_pos = sy * 1.1
    z_wheel = 0.35
    # Axle beam from chassis to wheel center
    beam(f"Axle_{sx}_{sy}", (sx * 0.6, y_pos, 0.45), (sx * 0.6, y_pos, z_wheel), 0.08, 0.08, MAT["metal"])
    # Joint sphere at wheel hub
    uv_sphere(f"Hub_{sx}_{sy}", (sx * 0.6, y_pos, z_wheel), radius=0.1, mat=MAT["hub"])
    # Wheel cylinder
    cylinder(f"Wheel_{sx}_{sy}", (sx * 0.6, y_pos, z_wheel), radius=0.4, depth=0.25, vertices=16, mat=MAT["tire"])
    # Rim detail
    cylinder(f"Rim_{sx}_{sy}", (sx * 0.6, y_pos, z_wheel), radius=0.25, depth=0.27, vertices=16, mat=MAT["rim"])

# 4. HEADLIGHTS (connected via beam to front)
for sx in (-1, 1):
    beam(f"Headlight_Mount_{sx}", (0, 1.3, 0.8), (sx * 0.5, 1.3, 0.8), 0.06, 0.06, MAT["metal"])
    uv_sphere(f"Headlight_{sx}", (sx * 0.5, 1.3, 0.8), radius=0.12, mat=MAT["glass"])

# 5. TAILLIGHTS (connected via beam to rear)
for sx in (-1, 1):
    beam(f"Taillight_Mount_{sx}", (0, -1.3, 0.8), (sx * 0.5, -1.3, 0.8), 0.06, 0.06, MAT["metal"])
    uv_sphere(f"Taillight_{sx}", (sx * 0.5, -1.3, 0.8), radius=0.1, mat=MAT["red_glass"])

print("Low-Poly Vehicle generated with beam-connected wheels and axles.")
    """.trimIndent()

    val EXAMPLE_FURNITURE = """
# PATTERN: Modern Furniture (Chair/Table/Sofa)
# Demonstrates: seat + legs via beam() + joint spheres, backrest with connected beams, slab construction.
import bpy
import math
from mathutils import Vector

random.seed(123)

# CHAIR - Shared parametric leg positions
leg_positions = [(0.2, 0.2), (-0.2, 0.2), (0.2, -0.2), (-0.2, -0.2)]

# 1. Seat
cube("Seat", (0, 0, 0.475), (0.5, 0.5, 0.05), MAT["wood"])

# 2. Legs with beam connections + joint spheres at seat
for lx, ly in leg_positions:
    # Beam from seat bottom to floor (exact connection)
    beam(f"Leg_{lx}_{ly}", (lx, ly, 0.45), (lx, ly, 0.0), 0.035, 0.035, MAT["wood"])
    # Joint sphere at seat connection
    uv_sphere(f"Joint_Seat_{lx}_{ly}", (lx, ly, 0.45), radius=0.04, mat=MAT["joint"])
    # Joint sphere at floor
    uv_sphere(f"Joint_Floor_{lx}_{ly}", (lx, ly, 0.0), radius=0.04, mat=MAT["joint"])

# 3. Backrest - beam-connected posts + slat
for lx in (-0.2, 0.2):
    # Backrest post (beam from seat rear to top)
    beam(f"BackPost_{lx}", (lx, 0.22, 0.45), (lx, 0.22, 1.35), 0.03, 0.03, MAT["wood"])
    uv_sphere(f"BackJoint_{lx}", (lx, 0.22, 1.35), radius=0.035, mat=MAT["joint"])
# Horizontal back slat (beam between posts)
beam("BackSlat", (-0.2, 0.22, 1.35), (0.2, 0.22, 1.35), 0.03, 0.04, MAT["wood"])

# TABLE - Separate group, same connection principles
cube("TableTop", (2, 0, 0.77), (1.0, 0.6, 0.04), MAT["wood_dark"])
table_legs = [(0.45, 0.25), (-0.45, 0.25), (0.45, -0.25), (-0.45, -0.25)]
for tx, ty in table_legs:
    beam(f"TableLeg_{tx}_{ty}", (2+tx, ty, 0.75), (2+tx, ty, 0.0), 0.04, 0.04, MAT["wood_dark"])
    uv_sphere(f"TableJoint_{tx}_{ty}", (2+tx, ty, 0.75), radius=0.045, mat=MAT["joint_dark"])

print("Furniture set generated with beam-connected legs and joint spheres.")
    """.trimIndent()

    val EXAMPLE_ARCHITECTURE = """
# PATTERN: Medieval Tower + Bridge
# Demonstrates: cylinder tower, conical roof, bridge deck + arches via beam() + joint spheres at connections.
import bpy
import math
from mathutils import Vector

random.seed(999)

# 1. TOWER - Stacked Z with cone transitions
cylinder("TowerBase", (0, 0, 3.0), radius=2.5, depth=6.0, vertices=24, mat=MAT["stone"])
# Conical roof - exact connection to tower top (tower top at Z=6, cone base at Z=6)
cone("Roof", (0, 0, 7.5), radius1=3.0, radius2=0.2, depth=3.0, vertices=24, mat=MAT["roof"])
# Roof peak joint
uv_sphere("RoofPeak", (0, 0, 9.0), radius=0.15, mat=MAT["gold"])

# 2. BRIDGE DECK
cube("BridgeDeck", (6, 0, 1.5), (8.0, 2.0, 0.3), MAT["wood"])

# 3. BRIDGE ARCHES - beam segments following parametric curve
for arch_x in (2.0, 10.0):
    def arch_point(i, segments=18):
        a = math.tau * i / segments
        r = 1.5
        return (arch_x + math.cos(a) * r, math.sin(a) * r, 0.5 + math.sin(a) * 1.5)
    for i in range(18):
        p1 = arch_point(i)
        p2 = arch_point(i + 1)
        beam(f"ArchSeg_{arch_x}_{i}", p1, p2, 0.2, 0.2, MAT["stone"])
    # Joint spheres at arch endpoints
    uv_sphere(f"ArchBase_{arch_x}_L", arch_point(0), radius=0.22, mat=MAT["stone"])
    uv_sphere(f"ArchBase_{arch_x}_R", arch_point(18), radius=0.22, mat=MAT["stone"])

# 4. RAILINGS - beam-connected posts + top rail
for side in (-1, 1):
    for i in range(9):
        x = 2.0 + i * 0.8
        y = side * 1.1
        # Post as beam from deck to rail height
        beam(f"Post_{side}_{i}", (x, y, 1.5), (x, y, 2.3), 0.08, 0.08, MAT["wood"])
        uv_sphere(f"PostTop_{side}_{i}", (x, y, 2.3), radius=0.09, mat=MAT["wood"])
    # Top rail as continuous beam
    beam(f"TopRail_{side}", (2.0, side*1.1, 2.3), (9.2, side*1.1, 2.3), 0.08, 0.08, MAT["wood"])

print("Medieval Tower & Bridge generated with beam-connected arches and railings.")
    """.trimIndent()

    val EXAMPLE_ROBOT = """
# PATTERN: Humanoid Robot / Mech
# Demonstrates: torso + limbs via beam() + joints (spheres) + head, mechanical materials.
import bpy
import math
from mathutils import Vector

random.seed(777)

MAT = {
    "metal": bpy.data.materials.new("Metal"),
    "joint": bpy.data.materials.new("Joint"),
    "glass": bpy.data.materials.new("Glass"),
    "glow": bpy.data.materials.new("Glow"),
}
MAT["metal"].diffuse_color = (0.6, 0.6, 0.65, 1.0)
MAT["joint"].diffuse_color = (0.2, 0.2, 0.25, 1.0)
MAT["glass"].diffuse_color = (0.3, 0.7, 1.0, 1.0)
MAT["glow"].diffuse_color = (1.0, 0.9, 0.2, 1.0)

# Torso
cube("Torso", (0, 0, 1.8), (0.6, 0.35, 1.0), MAT["metal"])

# Head
cube("Head", (0, 0, 2.6), (0.3, 0.25, 0.35), MAT["metal"])
uv_sphere("Visor", (0, 0.18, 2.6), radius=0.12, mat=MAT["glass"])

# Shoulders
for sx in (-1, 1):
    uv_sphere("Shoulder", (sx * 0.45, 0, 2.2), radius=0.18, mat=MAT["joint"])

# Arms (beam for upper/lower arm)
for sx in (-1, 1):
    beam("UpperArm", (sx * 0.45, 0, 2.1), (sx * 1.1, 0, 1.2), 0.12, 0.12, MAT["metal"])
    uv_sphere("Elbow", (sx * 1.1, 0, 1.2), radius=0.1, mat=MAT["joint"])
    beam("Forearm", (sx * 1.1, 0, 1.2), (sx * 1.5, 0, 0.3), 0.1, 0.1, MAT["metal"])
    cube("Hand", (sx * 1.5, 0, 0.15), (0.15, 0.1, 0.1), MAT["metal"])

# Hips
for sx in (-1, 1):
    uv_sphere("Hip", (sx * 0.2, 0, 1.2), radius=0.15, mat=MAT["joint"])

# Legs
for sx in (-1, 1):
    beam("Thigh", (sx * 0.2, 0, 1.1), (sx * 0.2, 0, 0.2), 0.14, 0.14, MAT["metal"])
    uv_sphere("Knee", (sx * 0.2, 0, 0.2), radius=0.12, mat=MAT["joint"])
    beam("Calf", (sx * 0.2, 0, 0.2), (sx * 0.2, 0, -0.6), 0.12, 0.12, MAT["metal"])
    cube("Foot", (sx * 0.2, 0.1, -0.65), (0.15, 0.25, 0.08), MAT["metal"])

# Chest glow
uv_sphere("Core", (0, -0.1, 1.8), radius=0.1, mat=MAT["glow"])

print("Humanoid Robot generated.")
    """.trimIndent()

    val EXAMPLE_SPACESHIP = """
# PATTERN: Sci-Fi Spaceship
# Demonstrates: fuselage (parametric_profile) + wings + engines + details via loops.
import bpy
import math
from mathutils import Vector

random.seed(2024)

MAT = {
    "hull": bpy.data.materials.new("Hull"),
    "engine": bpy.data.materials.new("Engine"),
    "glass": bpy.data.materials.new("Glass"),
    "accent": bpy.data.materials.new("Accent"),
}
MAT["hull"].diffuse_color = (0.25, 0.28, 0.35, 1.0)
MAT["engine"].diffuse_color = (0.1, 0.1, 0.15, 1.0)
MAT["glass"].diffuse_color = (0.4, 0.8, 1.0, 1.0)
MAT["accent"].diffuse_color = (1.0, 0.4, 0.2, 1.0)

# Fuselage via parametric_profile (revolved profile)
rings = [
    (0.0, 0.15, 0.0),    # nose tip
    (1.0, 0.4, 0.0),     # cockpit start
    (2.5, 0.8, 0.0),     # cockpit widest
    (4.0, 1.2, 0.0),     # main body
    (8.0, 1.1, 0.0),     # engine section start
    (9.5, 0.6, 0.0),     # engine taper
    (10.5, 0.1, 0.0),    # engine nozzle
]
parametric_profile("Fuselage", rings, 24, MAT["hull"])

# Cockpit canopy
uv_sphere("Canopy", (1.8, 0, 0.5), radius=0.5, mat=MAT["glass"])

# Wings (attached via beam to fuselage)
for sx in (-1, 1):
    # Wing root attachment beam
    beam(f"Wing_Root_{sx}", (2.0 * sx, 0, 0.1), (2.0 * sx, 0, 1.2), 0.15, 0.1, MAT["hull"])
    uv_sphere(f"Wing_Joint_{sx}", (2.0 * sx, 0, 1.2), radius=0.12, mat=MAT["accent"])
    # Wing membrane as beam-connected panel
    for w_i in range(6):
        t_w = w_i / 5.0
        wing_y = 0.0 + t_w * 3.5
        beam(f"Wing_Panel_{sx}_{w_i}", (2.0 * sx, 0, 1.2), (2.0 * sx + 2.5, wing_y, 0.3), 0.08, 0.08, MAT["hull"])
    # Winglets at wing tips
    cube("Winglet", (sx * 5.5, sx * 2.5, 0.2), (0.6, 0.6, 0.05), MAT["accent"])

# Engines (3 in triangle)
engine_positions = [(0, 0), (-0.5, -0.5), (0.5, -0.5)]
for ex, ey in engine_positions:
    cone("Engine", (8.5 + ex * 0.4, ey * 0.4, 0.0), radius1=0.35, radius2=0.15, depth=1.0, vertices=16, mat=MAT["engine"])
    # Engine glow
    uv_sphere("Glow", (9.5 + ex * 0.4, ey * 0.4, 0.0), radius=0.2, mat=MAT["accent"])

# Details: panel lines via loops
for i in range(12):
    z = i * 0.8
    ring("PanelLine", (0, 0, z), 1.1 + 0.1 * math.sin(z), MAT["accent"], segments=32, thickness=0.01)

print("Sci-Fi Spaceship generated.")
    """.trimIndent()

    fun selectExamples(prompt: String): List<String> {
        val lower = prompt.lowercase()
        return when {
            lower.contains("sword") || lower.contains("weapon") || lower.contains("blade") -> listOf(EXAMPLE_SWORD)
            lower.contains("dragon") || lower.contains("creature") || lower.contains("skeleton") -> listOf(EXAMPLE_DRAGON)
            lower.contains("serpent") || lower.contains("snake") || lower.contains("helix") -> listOf(EXAMPLE_SERPENT)
            lower.contains("tree") || lower.contains("plant") || lower.contains("nature") -> listOf(EXAMPLE_TREE)
            lower.contains("car") || lower.contains("vehicle") || lower.contains("truck") || lower.contains("motorcycle") || lower.contains("bike") -> listOf(EXAMPLE_VEHICLE)
            lower.contains("chair") || lower.contains("table") || lower.contains("furniture") || lower.contains("desk") || lower.contains("sofa") -> listOf(EXAMPLE_FURNITURE)
            lower.contains("tower") || lower.contains("castle") || lower.contains("building") || lower.contains("house") || lower.contains("architecture") || lower.contains("bridge") -> listOf(EXAMPLE_ARCHITECTURE)
            lower.contains("robot") || lower.contains("mech") || lower.contains("android") || lower.contains("cyborg") -> listOf(EXAMPLE_ROBOT)
            lower.contains("spaceship") || lower.contains("rocket") || lower.contains("ship") || lower.contains("ufo") -> listOf(EXAMPLE_SPACESHIP)
            else -> listOf(EXAMPLE_SWORD, EXAMPLE_DRAGON, EXAMPLE_VEHICLE, EXAMPLE_ARCHITECTURE) // diverse default
        }
    }
}
