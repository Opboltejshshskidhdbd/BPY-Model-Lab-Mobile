package com.example.engine

import android.content.Context
import java.io.IOException

/**
 * The verified example scripts, shipped as app assets so a new user's first model can be a
 * dragon rather than a cube. They are the same scripts the AI is trained on as its pattern
 * corpus, so tapping one shows the kind of output the assistant is aiming for.
 */
object BpyTemplateLibrary {

    /** One shipped example: where it lives in assets, and how it is presented. */
    private data class Shipped(
        val asset: String,
        val id: String,
        val title: String,
        val category: String,
        val description: String
    )

    private val SHIPPED = listOf(
        Shipped(
            asset = "examples/galaxy_axe.py",
            id = "galaxy_axe",
            title = "Galaxy Axe",
            category = "Weapons",
            description = "A two-handed axe cut from a spiral galaxy: a nebula blade with a starfield haft and a glowing core."
        ),
        Shipped(
            asset = "examples/godslayer_sword.py",
            id = "godslayer_sword",
            title = "Godslayer Sword",
            category = "Weapons",
            description = "A legendary greatsword on a display plinth, with octagonal edge plates, a halo of floating shards and a crimson ring."
        ),
        Shipped(
            asset = "examples/skeleton_dragon.py",
            id = "skeleton_dragon",
            title = "Skeleton Dragon",
            category = "Creatures",
            description = "A skeletal dragon stretched over volcanic terrain: a curved vertebral spine, rib cage, wing fingers and jagged peaks."
        ),
        Shipped(
            asset = "examples/sky_serpent.py",
            id = "sky_serpent",
            title = "Sky Serpent",
            category = "Creatures",
            description = "A long serpentine dragon coiled through the air, built from a tapering spine with scaled ridges and a horned head."
        ),
        Shipped(
            asset = "examples/world_tree.py",
            id = "world_tree",
            title = "World Tree",
            category = "Nature",
            description = "A colossal tree with a buttressed trunk, recursive branching and a canopy that fills the sky."
        ),
        Shipped(
            asset = "examples/sky_temple.py",
            id = "sky_temple",
            title = "Sky Temple",
            category = "Architecture",
            description = "A floating temple on a stone plateau: stepped terraces, carved columns and a tiled roof above the clouds."
        )
    )

    /**
     * The built-in primitives followed by the shipped examples. A missing or unreadable asset is
     * skipped rather than allowed to break the template list.
     */
    fun all(context: Context): List<BpyTemplate> {
        val builtIns = BpyTemplates.list
        val examples = SHIPPED.mapNotNull { shipped ->
            val code = try {
                context.assets.open(shipped.asset).use { it.readBytes().toString(Charsets.UTF_8) }
            } catch (_: IOException) {
                null
            } catch (_: Exception) {
                null
            }
            if (code.isNullOrBlank()) null
            else BpyTemplate(
                id = shipped.id,
                title = shipped.title,
                category = shipped.category,
                description = shipped.description,
                code = code
            )
        }
        return builtIns + examples
    }

    /** The example templates only — used to group the gallery. */
    fun examples(context: Context): List<BpyTemplate> = all(context).filter { it.id in SHIPPED.map { s -> s.id } }

    /** The short primitives — used to group the gallery. */
    fun primitives(context: Context): List<BpyTemplate> = all(context).filter { it.id !in SHIPPED.map { s -> s.id } }
}
