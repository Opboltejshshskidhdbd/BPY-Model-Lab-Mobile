package com.example.engine

data class BpyTemplate(
    val id: String,
    val title: String,
    val category: String,
    val description: String,
    val code: String
)

object BpyTemplates {
    val list: List<BpyTemplate> = listOf(
        BpyTemplate(
            id = "soda_bottle",
            title = "Classic Soda Bottle",
            category = "Roblox Props",
            description = "Authentic glass soda bottle with heel, body, label band, curved shoulder, neck, and crown cap.",
            code = """
import bpy
import math

# ====================================
# PROCEDURAL SODA BOTTLE (BLENDER 5.3)
# ====================================

# 1. Base / Bottom Heel
mat_glass = bpy.data.materials.new("EmeraldGlass")
mat_glass.diffuse_color = (0.10, 0.65, 0.42, 1.0)
bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=0.38, depth=0.30, location=(0, 0, 0.15))
bpy.context.active_object.data.materials.append(mat_glass)

# 2. Main Bottle Body
bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=0.40, depth=1.30, location=(0, 0, 0.95))
bpy.context.active_object.data.materials.append(mat_glass)

# 3. Label Band
mat_label = bpy.data.materials.new("SodaLabel")
mat_label.diffuse_color = (0.92, 0.15, 0.15, 1.0)
bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=0.41, depth=0.70, location=(0, 0, 0.95))
bpy.context.active_object.data.materials.append(mat_label)

# 4. Shoulder Conical Transition
bpy.ops.mesh.primitive_cone_add(vertices=24, radius1=0.40, radius2=0.15, depth=0.60, location=(0, 0, 1.90))
bpy.context.active_object.data.materials.append(mat_glass)

# 5. Slender Neck
bpy.ops.mesh.primitive_cylinder_add(vertices=20, radius=0.15, depth=0.60, location=(0, 0, 2.50))
bpy.context.active_object.data.materials.append(mat_glass)

# 6. Crown Lip Ring
bpy.ops.mesh.primitive_torus_add(major_radius=0.16, minor_radius=0.03, location=(0, 0, 2.78))
bpy.context.active_object.data.materials.append(mat_glass)

# 7. Crown Metal Cap
mat_cap = bpy.data.materials.new("CrownCap")
mat_cap.diffuse_color = (0.95, 0.85, 0.15, 1.0)
bpy.ops.mesh.primitive_cylinder_add(vertices=20, radius=0.17, depth=0.14, location=(0, 0, 2.87))
bpy.context.active_object.data.materials.append(mat_cap)

print("Classic Soda Bottle generated standing upright on ground (Z=0).")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "default_cube",
            title = "Blender Reference Cube",
            category = "Basics",
            description = "Standard Blender starting point with gold metallic cube at coordinate origin.",
            code = """
import bpy

# Clear existing objects and add cube
mat = bpy.data.materials.new("BlenderGold")
mat.diffuse_color = (0.96, 0.47, 0.13, 1.0)
bpy.ops.mesh.primitive_cube_add(size=2.0, location=(0, 0, 1.0))
bpy.context.active_object.data.materials.append(mat)
print("Created standard reference cube at origin.")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "lantern_form",
            title = "Faceted Lantern Form",
            category = "Signature",
            description = "The signature BPy Model Lab parametric twisted lantern with stacked faceted rings.",
            code = """
import bpy
import math

# A faceted, twisted lantern form
segments = 8
rings = [
    (0.00, 0.72, 0.00),
    (0.18, 0.84, 0.10),
    (0.72, 0.62, 0.34),
    (1.35, 0.52, 0.58),
    (1.92, 0.68, 0.80),
    (2.14, 0.58, 0.92),
]

vertices = []
faces = []

for height, radius, twist in rings:
    for i in range(segments):
        angle = (i / segments) * 6.28318 + twist
        vertices.append((
            math.cos(angle) * radius,
            math.sin(angle) * radius,
            height
        ))

for ring in range(len(rings) - 1):
    for i in range(segments):
        a = ring * segments + i
        b = ring * segments + (i + 1) % segments
        faces.append((a, b, b + segments, a + segments))

faces.append(tuple(range(segments - 1, -1, -1)))
faces.append(tuple((len(rings) - 1) * segments + i for i in range(segments)))

mesh = bpy.data.meshes.new("Lantern_Form")
mesh.from_pydata(vertices, [], faces)
mesh.update()

glass = bpy.data.materials.new("Lagoon Glass")
glass.diffuse_color = (0.22, 0.83, 0.93, 1.0)
mesh.materials.append(glass)

lantern = bpy.data.objects.new("Lantern_Form", mesh)
bpy.context.scene.collection.objects.link(lantern)
print("Lantern Form generated with %d vertices and %d faces" % (len(vertices), len(faces)))
            """.trimIndent()
        ),
        BpyTemplate(
            id = "low_poly_tree",
            title = "Low-Poly Tree",
            category = "Nature",
            description = "Stylized tree with cylindrical wood trunk and tiered conical foliage.",
            code = """
import bpy

# Tree Trunk
mat_bark = bpy.data.materials.new("Bark")
mat_bark.diffuse_color = (0.35, 0.18, 0.08, 1.0)
bpy.ops.mesh.primitive_cylinder_add(vertices=8, radius=0.22, depth=1.4, location=(0, 0, 0.7))
bpy.context.active_object.data.materials.append(mat_bark)

# Foliage Tiers
mat_leaves = bpy.data.materials.new("Leaves")
mat_leaves.diffuse_color = (0.12, 0.65, 0.28, 1.0)
bpy.ops.mesh.primitive_cone_add(vertices=8, radius1=1.4, radius2=0.0, depth=1.3, location=(0, 0, 1.8))
bpy.context.active_object.data.materials.append(mat_leaves)
bpy.ops.mesh.primitive_cone_add(vertices=8, radius1=1.1, radius2=0.0, depth=1.2, location=(0, 0, 2.7))
bpy.context.active_object.data.materials.append(mat_leaves)
bpy.ops.mesh.primitive_cone_add(vertices=8, radius1=0.75, radius2=0.0, depth=1.1, location=(0, 0, 3.5))
bpy.context.active_object.data.materials.append(mat_leaves)
print("Low-Poly Tree ready.")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "crystal_cluster",
            title = "Crystal Cluster",
            category = "Fantasy",
            description = "Spiky luminous crystal shard cluster growing from an irregular rock base.",
            code = """
import bpy
import math

# Rock Base
mat_rock = bpy.data.materials.new("Rock")
mat_rock.diffuse_color = (0.35, 0.36, 0.40, 1.0)
bpy.ops.mesh.primitive_cylinder_add(vertices=8, radius=1.3, depth=0.4, location=(0, 0, 0.2))
bpy.context.active_object.data.materials.append(mat_rock)

# Multiple Crystal Shards
mat_crystal = bpy.data.materials.new("Crystal")
mat_crystal.diffuse_color = (0.28, 0.52, 1.0, 1.0)
for i in range(7):
    angle = i * 0.9
    x = math.cos(angle) * 0.5
    y = math.sin(angle) * 0.5
    h = 1.0 + (i % 3) * 0.5
    bpy.ops.mesh.primitive_cone_add(vertices=6, radius1=0.22, depth=h, location=(x, y, h / 2 + 0.3))
    bpy.context.active_object.data.materials.append(mat_crystal)
print("Crystal cluster ready.")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "spotted_mushroom",
            title = "Spotted Mushroom",
            category = "Nature",
            description = "Smooth capped mushroom with stem and round decorative spots.",
            code = """
import bpy

# Mushroom Stem
mat_stem = bpy.data.materials.new("Stem")
mat_stem.diffuse_color = (0.93, 0.88, 0.78, 1.0)
bpy.ops.mesh.primitive_cylinder_add(vertices=16, radius=0.3, depth=1.2, location=(0, 0, 0.6))
bpy.context.active_object.data.materials.append(mat_stem)

# Mushroom Cap
mat_cap = bpy.data.materials.new("Cap")
mat_cap.diffuse_color = (0.92, 0.15, 0.18, 1.0)
bpy.ops.mesh.primitive_uv_sphere_add(segments=20, ring_count=12, radius=1.1, location=(0, 0, 1.3))
bpy.context.active_object.data.materials.append(mat_cap)

# Cap Spots
mat_spot = bpy.data.materials.new("Spot")
mat_spot.diffuse_color = (0.97, 0.97, 0.97, 1.0)
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.18, location=(0.4, 0.3, 1.8))
bpy.context.active_object.data.materials.append(mat_spot)
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.15, location=(-0.5, 0.2, 1.7))
bpy.context.active_object.data.materials.append(mat_spot)
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.16, location=(0.1, -0.6, 1.7))
bpy.context.active_object.data.materials.append(mat_spot)
print("Mushroom ready.")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "neon_ring",
            title = "Neon Ring Stand",
            category = "Sci-Fi",
            description = "Sci-fi holographic glowing ring supported on a metallic podium.",
            code = """
import bpy

# Glowing Ring
mat_neon = bpy.data.materials.new("Neon")
mat_neon.diffuse_color = (1.0, 0.12, 0.65, 1.0)
bpy.ops.mesh.primitive_torus_add(major_radius=1.2, minor_radius=0.12, location=(0, 0, 1.8))
bpy.context.active_object.data.materials.append(mat_neon)

# Metal Base and Post
mat_metal = bpy.data.materials.new("Metal")
mat_metal.diffuse_color = (0.45, 0.47, 0.52, 1.0)
bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=0.8, depth=0.15, location=(0, 0, 0.08))
bpy.context.active_object.data.materials.append(mat_metal)
bpy.ops.mesh.primitive_cylinder_add(vertices=16, radius=0.1, depth=0.9, location=(0, 0, 0.6))
bpy.context.active_object.data.materials.append(mat_metal)
print("Neon ring stand ready.")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "roblox_sword",
            title = "Roblox Fantasy Sword",
            category = "Roblox Props",
            description = "Game-ready low-poly fantasy blade with crossguard, grip, and diamond pommel.",
            code = """
import bpy

# Blade
mat = bpy.data.materials.new("BladeMat")
mat.diffuse_color = (0.85, 0.88, 0.95, 1.0)
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(0.12, 0.5, 3.8), location=(0, 0, 3.2))
bpy.context.active_object.data.materials.append(mat)

# Crossguard
mat_guard = bpy.data.materials.new("Guard")
mat_guard.diffuse_color = (0.85, 0.65, 0.13, 1.0)
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(0.35, 1.8, 0.3), location=(0, 0, 1.2))
bpy.context.active_object.data.materials.append(mat_guard)

# Handle Grip
mat_grip = bpy.data.materials.new("Grip")
mat_grip.diffuse_color = (0.30, 0.18, 0.10, 1.0)
bpy.ops.mesh.primitive_cylinder_add(radius=0.18, depth=1.2, vertices=16, location=(0, 0, 0.5))
bpy.context.active_object.data.materials.append(mat_grip)

# Pommel
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.32, location=(0, 0, -0.2))
bpy.context.active_object.data.materials.append(mat_guard)
print("Fantasy Blade created for Roblox Open Cloud export.")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "castle_tower",
            title = "Castle Watchtower",
            category = "Architecture",
            description = "Cylindrical medieval watchtower with conical roof and spiral stairs.",
            code = """
import bpy
import math

# Watchtower Body
mat_stone = bpy.data.materials.new("Stone")
mat_stone.diffuse_color = (0.55, 0.55, 0.58, 1.0)
bpy.ops.mesh.primitive_cylinder_add(radius=2.2, depth=7.0, vertices=24, location=(0, 0, 3.5))
bpy.context.active_object.data.materials.append(mat_stone)

# Conical Roof
mat_roof = bpy.data.materials.new("Roof")
mat_roof.diffuse_color = (0.65, 0.15, 0.12, 1.0)
bpy.ops.mesh.primitive_cone_add(radius1=2.8, radius2=0.0, depth=3.0, vertices=24, location=(0, 0, 8.5))
bpy.context.active_object.data.materials.append(mat_roof)

# Spiral Stairs
mat_wood = bpy.data.materials.new("Wood")
mat_wood.diffuse_color = (0.45, 0.30, 0.16, 1.0)
for i in range(10):
    angle = i * 0.5
    x = 2.8 * math.cos(angle)
    y = 2.8 * math.sin(angle)
    z = i * 0.6 + 0.6
    bpy.ops.mesh.primitive_cube_add(size=0.8, scale=(1.2, 0.6, 0.2), location=(x, y, z))
    bpy.context.active_object.data.materials.append(mat_wood)

print("Castle Watchtower generated.")
            """.trimIndent()
        )
    )
}
