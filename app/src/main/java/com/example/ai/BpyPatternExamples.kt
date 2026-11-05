package com.example.ai

/**
 * Curated Pattern Examples extracted from the Example/ folder.
 * Injected into AI prompts to guide procedural model generation (Swords, Dragons, Serpents, Trees).
 */
object BpyPatternExamples {

    const val EXAMPLE_SWORD = """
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

    const val EXAMPLE_DRAGON = """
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
        beam("NeuralSpine", p, (p.x, p.y, p.z + 0.8), 0.15, BONE_DARK)

# 3. Rib Cage Loops
for i in range(9):
    t = 0.25 + i * 0.057
    p = spine_point(t)
    for side in (-1, 1):
        start = (p.x, p.y + side * 0.18, p.z - 0.05)
        mid = (p.x - 0.22, p.y + side * 1.0, p.z + 0.75)
        end = (p.x + 0.22, p.y + side * 1.5, p.z + 0.16)
        beam("RibUpper", start, mid, 0.18, BONE)
        beam("RibLower", mid, end, 0.15, BONE_LIGHT)
    """.trimIndent()

    const val EXAMPLE_SERPENT = """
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

    const val EXAMPLE_TREE = """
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

    fun selectExamples(prompt: String): List<String> {
        val lower = prompt.lowercase()
        return when {
            lower.contains("sword") || lower.contains("weapon") || lower.contains("blade") -> listOf(EXAMPLE_SWORD)
            lower.contains("dragon") || lower.contains("creature") || lower.contains("skeleton") -> listOf(EXAMPLE_DRAGON)
            lower.contains("serpent") || lower.contains("snake") || lower.contains("helix") -> listOf(EXAMPLE_SERPENT)
            lower.contains("tree") || lower.contains("plant") || lower.contains("nature") -> listOf(EXAMPLE_TREE)
            else -> listOf(EXAMPLE_SWORD, EXAMPLE_DRAGON) // default diverse pair for general prompts
        }
    }
}
