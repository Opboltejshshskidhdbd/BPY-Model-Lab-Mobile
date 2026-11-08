package com.example.ai

/**
 * Procedural offline generator for BPY scripts when AI is unavailable.
 * Creates real Blender Python code from templates.
 */
object OfflineBpyGenerator {

    fun generate(prompt: String): String {
        val lower = prompt.lowercase()
        return when {
            lower.contains("bottle") || lower.contains("soda") || lower.contains("flask") || lower.contains("potion") || lower.contains("drink") -> generateBottle()
            lower.contains("sword") || lower.contains("weapon") || lower.contains("blade") -> generateSword()
            lower.contains("tree") || lower.contains("plant") || lower.contains("forest") -> generateTree()
            lower.contains("car") || lower.contains("vehicle") || lower.contains("truck") -> generateCar()
            lower.contains("chair") || lower.contains("table") || lower.contains("furniture") -> generateChair()
            lower.contains("tower") || lower.contains("castle") || lower.contains("building") -> generateTower()
            else -> generateGeneric(prompt)
        }
    }

    private fun generateBottle(): String = """
import bpy

# Procedural Authentic Soda Bottle
# Blender 5.3 Z-Up coordinate space

# 1. Base / Bottom Heel
bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=0.38, depth=0.3, location=(0, 0, 0.15))
mat_glass = bpy.data.materials.new("BottleGlass")
mat_glass.diffuse_color = (0.12, 0.65, 0.45, 1.0) # Emerald glass

# 2. Main Bottle Body
bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=0.40, depth=1.3, location=(0, 0, 0.95))

# 3. Soda Brand Label Band
bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=0.41, depth=0.7, location=(0, 0, 0.95))
mat_label = bpy.data.materials.new("SodaLabel")
mat_label.diffuse_color = (0.92, 0.15, 0.15, 1.0) # Classic soda red

# 4. Bottle Shoulder (Conical Transition)
bpy.ops.mesh.primitive_cone_add(vertices=24, radius1=0.40, radius2=0.15, depth=0.6, location=(0, 0, 1.90))

# 5. Bottle Neck
bpy.ops.mesh.primitive_cylinder_add(vertices=20, radius=0.15, depth=0.6, location=(0, 0, 2.50))

# 6. Crown Lip Ring
bpy.ops.mesh.primitive_torus_add(major_radius=0.16, minor_radius=0.03, location=(0, 0, 2.78))

# 7. Crown Cap
bpy.ops.mesh.primitive_cylinder_add(vertices=20, radius=0.17, depth=0.14, location=(0, 0, 2.87))
mat_cap = bpy.data.materials.new("BottleCap")
mat_cap.diffuse_color = (0.95, 0.85, 0.15, 1.0) # Golden yellow cap

print("Procedural Soda Bottle assembled with 7 aligned sections standing upright.")
""".trimIndent()

    private fun generateSword(): String = """
import bpy

# Procedural Fantasy Blade
# Blade
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(0.10, 0.45, 3.6), location=(0, 0, 3.1))
mat_steel = bpy.data.materials.new("Steel")
mat_steel.diffuse_color = (0.85, 0.88, 0.95, 1.0)

# Crossguard
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(0.35, 1.7, 0.25), location=(0, 0, 1.25))
mat_gold = bpy.data.materials.new("GuardGold")
mat_gold.diffuse_color = (0.92, 0.72, 0.18, 1.0)

# Grip
bpy.ops.mesh.primitive_cylinder_add(radius=0.15, depth=1.1, vertices=16, location=(0, 0, 0.6))
mat_leather = bpy.data.materials.new("Leather")
mat_leather.diffuse_color = (0.32, 0.18, 0.10, 1.0)

# Pommel
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.28, location=(0, 0, 0.05))

print("Fantasy Sword created.")
""".trimIndent()

    private fun generateTree(): String = """
import bpy

# Stylized Pine Tree
# Trunk
bpy.ops.mesh.primitive_cylinder_add(vertices=12, radius=0.25, depth=1.6, location=(0, 0, 0.8))
mat_wood = bpy.data.materials.new("TrunkWood")
mat_wood.diffuse_color = (0.35, 0.20, 0.10, 1.0)

# Foliage Cones
bpy.ops.mesh.primitive_cone_add(vertices=12, radius1=1.5, radius2=0.0, depth=1.5, location=(0, 0, 2.0))
bpy.ops.mesh.primitive_cone_add(vertices=12, radius1=1.2, radius2=0.0, depth=1.4, location=(0, 0, 3.0))
bpy.ops.mesh.primitive_cone_add(vertices=12, radius1=0.8, radius2=0.0, depth=1.2, location=(0, 0, 3.9))
mat_pine = bpy.data.materials.new("PineNeedles")
mat_pine.diffuse_color = (0.08, 0.45, 0.20, 1.0)

print("Pine Tree generated.")
""".trimIndent()

    private fun generateCar(): String = """
import bpy
import math
from mathutils import Vector

# Low-Poly Vehicle with beam-connected wheels and axles
random.seed(42)

# Materials
MAT = {
    "body": bpy.data.materials.new("Body"),
    "chassis": bpy.data.materials.new("Chassis"),
    "metal": bpy.data.materials.new("Metal"),
    "hub": bpy.data.materials.new("Hub"),
    "tire": bpy.data.materials.new("Tire"),
    "rim": bpy.data.materials.new("Rim"),
    "glass": bpy.data.materials.new("Glass"),
    "red_glass": bpy.data.materials.new("RedGlass"),
}
MAT["body"].diffuse_color = (0.15, 0.45, 0.95, 1.0)
MAT["chassis"].diffuse_color = (0.08, 0.08, 0.1, 1.0)
MAT["metal"].diffuse_color = (0.6, 0.6, 0.65, 1.0)
MAT["hub"].diffuse_color = (0.4, 0.4, 0.45, 1.0)
MAT["tire"].diffuse_color = (0.12, 0.12, 0.12, 1.0)
MAT["rim"].diffuse_color = (0.7, 0.7, 0.75, 1.0)
MAT["glass"].diffuse_color = (0.2, 0.3, 0.4, 1.0)
MAT["red_glass"].diffuse_color = (0.9, 0.1, 0.1, 1.0)

# CHASSIS (stacked along Z)
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(1.2, 2.4, 0.3), location=(0, 0, 0.15))
bpy.context.active_object.data.materials.append(MAT["chassis"])
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(1.1, 2.2, 0.1), location=(0, 0, 0.5))
bpy.context.active_object.data.materials.append(MAT["chassis"])

# CABIN
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(1.0, 1.0, 0.4), location=(0, -0.4, 1.0))
bpy.context.active_object.data.materials.append(MAT["body"])
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(1.0, 1.0, 0.1), location=(0, -0.4, 1.35))
bpy.context.active_object.data.materials.append(MAT["body"])

# Cabin pillars (beam from chassis to roof)
for sy in (-0.5, 0.5):
    for t in (0.1, 0.9):
        y_pos = -1.2 + 2.4 * t
        # Axle beam from chassis floor to cabin base
        bpy.ops.mesh.primitive_cylinder_add(radius=0.05, depth=0.85, location=(0, y_pos, 0.9))
        bpy.context.active_object.rotation_euler = (0, 0, 0)
        bpy.context.active_object.data.materials.append(MAT["metal"])

# WHEELS WITH AXLES (beam connections + joint spheres at hubs)
wheel_params = [
    (1,  1),   # front right
    (-1, 1),   # front left
    (1,  -1),  # rear right
    (-1, -1),  # rear left
]
for sx, sy in wheel_params:
    y_pos = sy * 1.1
    z_wheel = 0.35
    # Axle beam from chassis to wheel center
    bpy.ops.mesh.primitive_cylinder_add(radius=0.08, depth=0.1, location=(sx * 0.6, y_pos, 0.4))
    bpy.context.active_object.rotation_euler = (math.pi/2, 0, 0)
    bpy.context.active_object.data.materials.append(MAT["metal"])
    # Joint sphere at wheel hub
    bpy.ops.mesh.primitive_uv_sphere_add(radius=0.1, location=(sx * 0.6, y_pos, z_wheel))
    bpy.context.active_object.data.materials.append(MAT["hub"])
    # Wheel cylinder
    bpy.ops.mesh.primitive_cylinder_add(vertices=16, radius=0.4, depth=0.25, location=(sx * 0.6, y_pos, z_wheel))
    bpy.context.active_object.rotation_euler = (math.pi/2, 0, 0)
    bpy.context.active_object.data.materials.append(MAT["tire"])
    # Rim detail
    bpy.ops.mesh.primitive_cylinder_add(vertices=16, radius=0.25, depth=0.27, location=(sx * 0.6, y_pos, z_wheel))
    bpy.context.active_object.rotation_euler = (math.pi/2, 0, 0)
    bpy.context.active_object.data.materials.append(MAT["rim"])

# HEADLIGHTS (connected via beam to front)
for sx in (-1, 1):
    bpy.ops.mesh.primitive_cylinder_add(radius=0.06, depth=0.5, location=(sx * 0.25, 1.3, 0.8))
    bpy.context.active_object.rotation_euler = (0, math.pi/2, 0)
    bpy.context.active_object.data.materials.append(MAT["metal"])
    bpy.ops.mesh.primitive_uv_sphere_add(radius=0.12, location=(sx * 0.5, 1.3, 0.8))
    bpy.context.active_object.data.materials.append(MAT["glass"])

# TAILLIGHTS (connected via beam to rear)
for sx in (-1, 1):
    bpy.ops.mesh.primitive_cylinder_add(radius=0.06, depth=0.5, location=(sx * 0.25, -1.3, 0.8))
    bpy.context.active_object.rotation_euler = (0, math.pi/2, 0)
    bpy.context.active_object.data.materials.append(MAT["metal"])
    bpy.ops.mesh.primitive_uv_sphere_add(radius=0.1, location=(sx * 0.5, -1.3, 0.8))
    bpy.context.active_object.data.materials.append(MAT["red_glass"])

print("Low-Poly Vehicle generated with beam-connected wheels and axles.")
""".trimIndent()

    private fun generateChair(): String = """
import bpy
import math

# Modern Dining Chair - beam-connected legs with joint spheres
random.seed(123)

# Materials
MAT = {
    "wood": bpy.data.materials.new("Wood"),
    "joint": bpy.data.materials.new("Joint"),
}
MAT["wood"].diffuse_color = (0.65, 0.45, 0.25, 1.0)
MAT["joint"].diffuse_color = (0.35, 0.22, 0.15, 1.0)

# SEAT
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(0.5, 0.5, 0.05), location=(0, 0, 0.475))
bpy.context.active_object.data.materials.append(MAT["wood"])

# LEGS - beam from seat to floor + joint spheres at both ends
leg_positions = [(0.2, 0.2), (-0.2, 0.2), (0.2, -0.2), (-0.2, -0.2)]
for lx, ly in leg_positions:
    # Leg beam (seat bottom to floor)
    bpy.ops.mesh.primitive_cylinder_add(radius=0.035, depth=0.45, location=(lx, ly, 0.25))
    bpy.context.active_object.data.materials.append(MAT["wood"])
    # Joint at seat connection
    bpy.ops.mesh.primitive_uv_sphere_add(radius=0.04, location=(lx, ly, 0.45))
    bpy.context.active_object.data.materials.append(MAT["joint"])
    # Joint at floor
    bpy.ops.mesh.primitive_uv_sphere_add(radius=0.04, location=(lx, ly, 0.0))
    bpy.context.active_object.data.materials.append(MAT["joint"])

# BACKREST - beam-connected posts + top slat beam
for lx in (-0.2, 0.2):
    # Backrest post
    bpy.ops.mesh.primitive_cylinder_add(radius=0.03, depth=0.9, location=(lx, 0.22, 0.9))
    bpy.context.active_object.data.materials.append(MAT["wood"])
    # Joint at top
    bpy.ops.mesh.primitive_uv_sphere_add(radius=0.035, location=(lx, 0.22, 1.35))
    bpy.context.active_object.data.materials.append(MAT["joint"])
# Top slat as beam between posts
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(0.4, 0.04, 0.4), location=(0, 0.22, 1.35))
bpy.context.active_object.data.materials.append(MAT["wood"])

print("Dining Chair generated with beam-connected legs and joint spheres.")
""".trimIndent()

    private fun generateTower(): String = """
import bpy
import math
from mathutils import Vector

# Medieval Watchtower - cone transition + beam-connected details
random.seed(999)

# Materials
MAT = {
    "stone": bpy.data.materials.new("Stone"),
    "roof": bpy.data.materials.new("Roof"),
    "wood": bpy.data.materials.new("Wood"),
    "gold": bpy.data.materials.new("Gold"),
}
MAT["stone"].diffuse_color = (0.55, 0.55, 0.58, 1.0)
MAT["roof"].diffuse_color = (0.75, 0.25, 0.20, 1.0)
MAT["wood"].diffuse_color = (0.5, 0.3, 0.15, 1.0)
MAT["gold"].diffuse_color = (0.95, 0.8, 0.15, 1.0)

# TOWER BASE
bpy.ops.mesh.primitive_cylinder_add(radius=2.5, depth=6.0, vertices=24, location=(0, 0, 3.0))
bpy.context.active_object.data.materials.append(MAT["stone"])

# CONICAL ROOF - exact connection to tower top (tower top at Z=6, cone base at Z=6)
bpy.ops.mesh.primitive_cone_add(radius1=3.0, radius2=0.2, depth=3.0, vertices=24, location=(0, 0, 7.5))
bpy.context.active_object.data.materials.append(MAT["roof"])

# Roof peak joint
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.15, location=(0, 0, 9.0))
bpy.context.active_object.data.materials.append(MAT["gold"])

# WINDOWS - beam-connected to tower wall
for level in (1.5, 3.0, 4.5):
    for angle in (0, math.pi/2, math.pi, 3*math.pi/2):
        x = math.cos(angle) * 2.55
        y = math.sin(angle) * 2.55
        z = level
        # Window frame beam from wall
        bpy.ops.mesh.primitive_cylinder_add(radius=0.04, depth=0.55, location=(x, y, z))
        bpy.context.active_object.rotation_euler = (0, angle, 0)
        bpy.context.active_object.data.materials.append(MAT["wood"])
        # Window glass
        bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(0.6, 0.02, 0.4), location=(x + math.cos(angle)*0.3, y + math.sin(angle)*0.3, z))
        mat_glass = bpy.data.materials.new("Glass")
        mat_glass.diffuse_color = (0.2, 0.4, 0.6, 1.0)
        bpy.context.active_object.data.materials.append(mat_glass)

# DOOR - beam-connected
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(1.2, 0.2, 2.0), location=(0, 2.6, 1.0))
bpy.context.active_object.data.materials.append(MAT["wood"])

print("Castle Watchtower generated with cone transition and beam-connected details.")
""".trimIndent()

    private fun generateGeneric(prompt: String): String = """
import bpy
import math
from mathutils import Vector

# Procedural Geometry for: $prompt
random.seed(1337)

# Materials
MAT = {
    "base": bpy.data.materials.new("BaseMaterial"),
    "core": bpy.data.materials.new("CoreOrb"),
    "ring": bpy.data.materials.new("OrbitRing"),
    "accent": bpy.data.materials.new("Accent"),
}
MAT["base"].diffuse_color = (0.25, 0.35, 0.45, 1.0)
MAT["core"].diffuse_color = (0.96, 0.47, 0.13, 1.0)
MAT["ring"].diffuse_color = (0.22, 0.83, 0.93, 1.0)
MAT["accent"].diffuse_color = (1.0, 0.4, 0.2, 1.0)

# BASE PEDESTAL
bpy.ops.mesh.primitive_cylinder_add(radius=1.2, depth=0.3, vertices=24, location=(0, 0, 0.15))
bpy.context.active_object.data.materials.append(MAT["base"])

# CENTRAL CORE
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.9, segments=24, ring_count=14, location=(0, 0, 1.35))
bpy.context.active_object.data.materials.append(MAT["core"])

# ORBITING RING (beam segments forming circle)
for i in range(32):
    a1 = math.tau * i / 32
    a2 = math.tau * (i + 1) / 32
    p1 = (math.cos(a1) * 1.5, math.sin(a1) * 1.5, 1.35)
    p2 = (math.cos(a2) * 1.5, math.sin(a2) * 1.5, 1.35)
    # Ring segment as beam
    bpy.ops.mesh.primitive_cylinder_add(radius=0.08, depth=0.08, location=((p1[0]+p2[0])/2, (p1[1]+p2[1])/2, 1.35))
    bpy.context.active_object.data.materials.append(MAT["ring"])

# ACCENT SPIKES (beam from core surface outward)
for i in range(8):
    angle = math.tau * i / 8
    start = (math.cos(angle) * 0.9, math.sin(angle) * 0.9, 1.35)
    end = (math.cos(angle) * 2.0, math.sin(angle) * 2.0, 1.35 + 0.5)
    bpy.ops.mesh.primitive_cylinder_add(radius=0.05, depth=0.05, location=((start[0]+end[0])/2, (start[1]+end[1])/2, (start[2]+end[2])/2))
    bpy.context.active_object.data.materials.append(MAT["accent"])

print("Procedural 3D model generated for '$prompt'.")
""".trimIndent().replace("\$prompt", prompt)
}