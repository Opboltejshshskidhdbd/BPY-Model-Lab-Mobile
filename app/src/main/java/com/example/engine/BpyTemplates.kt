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
            id = "default_cube",
            title = "Blender Default Scene",
            category = "Basics",
            description = "Standard Blender starting point with colored reference cube and coordinate origin.",
            code = """
import bpy

# Clear existing mesh objects
bpy.ops.mesh.primitive_cube_add(size=2.0, location=(0, 0, 0))

# Create gold metallic material
mat = bpy.data.materials.new(name="BlenderGold")
mat.diffuse_color = (0.95, 0.65, 0.15, 1.0)
print("Created standard reference cube at origin.")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "castle_tower",
            title = "Medieval Castle Tower",
            category = "Architecture",
            description = "A cylindrical castle watchtower with battlements and spiral stairs.",
            code = """
import bpy
import math

# Tower Base Cylinder
bpy.ops.mesh.primitive_cylinder_add(radius=2.5, depth=8.0, vertices=28, location=(0, 0, 4.0))

# Tower Roof Cone
bpy.ops.mesh.primitive_cone_add(radius1=3.0, depth=3.5, vertices=28, location=(0, 0, 9.5))

# Spiral Stone Steps around tower
for i in range(12):
    angle = i * 0.45
    r = 3.2
    x = r * math.cos(angle)
    y = r * math.sin(angle)
    z = i * 0.6 + 0.5
    bpy.ops.mesh.primitive_cube_add(size=0.8, scale=(1.4, 0.6, 0.2), location=(x, y, z))

print("Castle Watchtower generated with spiral stairs!")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "scifi_crate",
            title = "Sci-Fi Cargo Crate",
            category = "Game Assets",
            description = "Reinforced sci-fi supply crate with beveled frame and cyber corner latches.",
            code = """
import bpy

# Main Crate Body
bpy.ops.mesh.primitive_cube_add(size=2.4, location=(0, 0, 1.2))

# Top and Bottom Reinforcement Rings
bpy.ops.mesh.primitive_torus_add(major_radius=1.35, minor_radius=0.18, location=(0, 0, 2.0))
bpy.ops.mesh.primitive_torus_add(major_radius=1.35, minor_radius=0.18, location=(0, 0, 0.4))

# Corner Protective Nodes
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.35, location=(1.1, 1.1, 2.3))
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.35, location=(-1.1, 1.1, 2.3))
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.35, location=(1.1, -1.1, 2.3))
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.35, location=(-1.1, -1.1, 2.3))

print("Sci-Fi Cargo Crate successfully assembled.")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "pine_tree",
            title = "Low-Poly Pine Tree",
            category = "Nature",
            description = "Stylized evergreen tree with stepped foliage tiers and wooden trunk.",
            code = """
import bpy

# Tree Trunk
bpy.ops.mesh.primitive_cylinder_add(radius=0.4, depth=2.5, vertices=12, location=(0, 0, 1.25))

# Foliage Cones - Layer 1 (Bottom)
bpy.ops.mesh.primitive_cone_add(radius1=2.4, depth=2.2, vertices=12, location=(0, 0, 2.8))

# Foliage Cones - Layer 2 (Middle)
bpy.ops.mesh.primitive_cone_add(radius1=1.8, depth=2.0, vertices=12, location=(0, 0, 4.0))

# Foliage Cones - Layer 3 (Top Peak)
bpy.ops.mesh.primitive_cone_add(radius1=1.2, depth=1.8, vertices=12, location=(0, 0, 5.1))

print("Low-Poly Pine Tree generated.")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "roblox_sword",
            title = "Roblox Fantasy Sword",
            category = "Roblox",
            description = "Game-ready low-poly fantasy blade with guard, wrapped grip, and diamond pommel.",
            code = """
import bpy

# Blade
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(0.12, 0.5, 4.0), location=(0, 0, 3.2))

# Crossguard
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(0.3, 1.8, 0.3), location=(0, 0, 1.1))

# Handle Grip
bpy.ops.mesh.primitive_cylinder_add(radius=0.18, depth=1.2, vertices=16, location=(0, 0, 0.45))

# Pommel
bpy.ops.mesh.primitive_uv_sphere_add(radius=0.32, location=(0, 0, -0.2))

print("Fantasy Blade created for Roblox Open Cloud export.")
            """.trimIndent()
        ),
        BpyTemplate(
            id = "mobius_math",
            title = "Parametric Mobius Ring",
            category = "Math & Physics",
            description = "Mathematical surface with a single continuous boundary curve.",
            code = """
import bpy
import math

# Generate Mobius Strip Ring
for i in range(24):
    u = i * (2.0 * math.pi / 24)
    v = math.sin(u * 0.5)
    x = (2.5 + v * 0.4) * math.cos(u)
    y = (2.5 + v * 0.4) * math.sin(u)
    z = math.cos(u * 0.5) * 0.8
    bpy.ops.mesh.primitive_cube_add(size=0.3, location=(x, y, z))

print("Mathematical Mobius geometry generated.")
            """.trimIndent()
        )
    )
}
