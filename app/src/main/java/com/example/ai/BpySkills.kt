package com.example.ai

import android.content.Context
import java.util.concurrent.atomic.AtomicReference

/**
 * The skill library, read from the app's own assets.
 *
 * A skill is a piece of knowledge that is worth having but not worth carrying in every
 * request. The library holds forty-six of them: how to sculpt, how to rig, how to keep a
 * mesh from falling apart, how to get a product shot right. Some carry Python that the
 * engine can run.
 *
 * The way they are used is progressive disclosure, the same way a code assistant uses
 * its own skills. The name and one line of every skill go into the system prompt, which
 * is a few hundred words. The body of a skill is only read when the request is about
 * that skill, so the model is given the knowledge it needs and not the knowledge it does
 * not.
 */
object BpySkills {

    /** One skill: what it is called, when it applies, and the whole of its instructions. */
    data class Skill(
        val name: String,
        val description: String,
        val body: String,
        val pack: String,
        val scripts: List<String>,
        val references: List<String>,
        /** Every file under the skill's own folder, as an asset path. */
        val files: List<String>
    )

    private const val ROOT = "skills"

    /** Words too common to mean anything when matching a request against a description. */
    private val NOISE = setOf(
        "this", "that", "with", "from", "when", "using", "into", "make", "uses", "your",
        "their", "them", "they", "for", "and", "the", "you", "are", "not", "any", "all",
        "use", "via", "per", "its", "has", "was", "can", "how", "what", "does", "each"
    )

    @Volatile private var context: Context? = null
    private val cache = AtomicReference<List<Skill>?>(null)

    /** Called once when the app starts. Safe to call again. */
    fun init(appContext: Context) {
        if (context == null) context = appContext.applicationContext
    }

    /** Throws away the scan, so a newly installed skill can be picked up. */
    fun clearCache() {
        cache.set(null)
    }

    /** Every skill, read once and kept. */
    fun all(): List<Skill> {
        cache.get()?.let { return it }
        val ctx = context ?: return emptyList()
        val found = mutableListOf<Skill>()
        try {
            // The asset manager's list call is a Java method, and a Java method's return
            // can be null, so the call is unwrapped step by step: get the result, accept
            // that it may not have arrived, take the safe call on it, and fall back. The
            // fallback is given its type outright, because an empty list with no type
            // argument is something the compiler has to guess at.
            val packs: List<String> =
                runCatching { ctx.assets.list(ROOT) }
                    .getOrNull()
                    ?.toList()
                    ?: emptyList<String>()
            for (pack in packs) {
                // A pack is a folder. A file at this level is not, however its name is
                // spelled, and a folder's name may itself carry a full stop.
                if (!isFolder(ctx, "$ROOT/$pack")) continue
                val skillNames: List<String> =
                    runCatching { ctx.assets.list("$ROOT/$pack") }
                        .getOrNull()
                        ?.toList()
                        ?: emptyList<String>()
                for (skill in skillNames) {
                    if (!isFolder(ctx, "$ROOT/$pack/$skill")) continue
                    val path = "$ROOT/$pack/$skill/SKILL.md"
                    val text = try {
                        ctx.assets.open(path).bufferedReader().use { it.readText() }
                    } catch (_: Throwable) {
                        continue
                    }
                    val parsed = parse(text) ?: continue
                    // A skill's own folder holds more than its text: reference
                    // documents, scripts, and the helper modules those scripts import.
                    // The whole folder is listed, because a script that imports a
                    // sibling cannot run without the sibling.
                    val everything = listFiles(ctx, "$ROOT/$pack/$skill")
                    val scripts = everything.filter { it.endsWith(".py") }
                    // A skill's body is often a pointer: "see references/characters.md".
                    // The references are the knowledge, so they are listed here and can
                    // be fetched on their own rather than read out of the body.
                    val references = everything.filter {
                        it.endsWith(".md") && it.contains("/references/")
                    }
                    found.add(Skill(parsed.name, parsed.description, parsed.body, pack, scripts, references, everything))
                }
            }
        } catch (_: Throwable) {
            return emptyList()
        }
        val sorted = found.sortedBy { it.name.lowercase() }
        cache.set(sorted)
        return sorted
    }

    /**
     * Whether an asset path is a folder.
     *
     * The asset manager does not say. Listing a file returns an empty array rather than
     * an error on some versions of Android, so the only reliable test is to try opening
     * it: a file opens, a folder does not.
     */
    private fun isFolder(ctx: Context, path: String): Boolean =
        runCatching { ctx.assets.open(path).close() }.isFailure

    /**
     * Every file under a folder in the assets, as paths relative to the assets root.
     *
     * The asset manager lists one folder at a time, so a skill's tree is walked by hand.
     */
    private fun listFiles(ctx: Context, folder: String): List<String> {
        val out = mutableListOf<String>()
        fun walk(path: String) {
            val entries: List<String> =
                runCatching { ctx.assets.list(path) }
                    .getOrNull()
                    ?.toList()
                    ?: emptyList<String>()
            for (entry in entries) {
                val child = "$path/$entry"
                if (isFolder(ctx, child)) {
                    walk(child)
                } else {
                    out.add(child)
                }
            }
        }
        walk(folder)
        return out
    }

    /**
     * The one-line list of every skill.
     *
     * This is what the model sees before it knows what the request is, so it is kept to a
     * name and a short description. Everything else waits until the request earns it.
     */
    fun manifest(): String {
        val skills = all()
        if (skills.isEmpty()) return ""
        return skills.joinToString("\n") { "- ${it.name}: ${it.description.take(120)}" }
    }

    /**
     * The skills a request is actually about.
     *
     * A skill scores on the words its name and description share with the request. The
     * words that appear in every description are ignored, because they match every
     * request and would make the choice meaningless.
     */
    fun select(request: String, limit: Int = 2): List<Skill> {
        val skills = all()
        if (skills.isEmpty()) return emptyList()
        val asked = request.lowercase().split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 4 && it !in NOISE }
            .toSet()
        if (asked.isEmpty()) return emptyList()
        return skills.map { skill ->
            val words = (skill.name + " " + skill.description).lowercase()
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 4 && it !in NOISE }
                .toSet()
            var score = 0
            for (word in words) if (word in asked) score += 2
            // A word in the name is a stronger signal than one in the description.
            for (word in skill.name.lowercase().split(Regex("[^a-z0-9]+"))) {
                if (word.length >= 4 && word in asked) score += 3
            }
            skill to score
        }.filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    /** The whole of one skill, by name. */
    fun body(name: String): String? {
        val wanted = name.trim().lowercase()
        return all().firstOrNull { it.name.lowercase() == wanted }?.body
    }

    /** The asset paths of a skill's Python, so they can be copied out and run in Blender. */
    fun scriptsFor(name: String): List<String> {
        val wanted = name.trim().lowercase()
        return all().firstOrNull { it.name.lowercase() == wanted }?.scripts.orEmpty()
    }

    /** A skill and everything it says, ready to be put in a prompt. */
    fun section(name: String): String? {
        val skill = all().firstOrNull { it.name.trim().lowercase() == name.trim().lowercase() } ?: return null
        val text = StringBuilder()
        text.append("### Skill: ").append(skill.name).append("\n\n")
        text.append(skill.body)
        if (skill.references.isNotEmpty()) {
            text.append("\n\nThis skill has more detail in separate documents. Ask for one with\n")
            text.append("bpy_get_reference(skill=\"").append(skill.name).append("\", file=...):\n")
            skill.references.forEach { text.append("- ").append(it.substringAfterLast('/')).append('\n') }
        }
        if (skill.scripts.isNotEmpty()) {
            text.append("\n\nScripts you can run in the engine:\n")
            skill.scripts.forEach { text.append("- ").append(it).append('\n') }
        }
        return text.toString()
    }

    /** The asset paths of a skill's reference documents. */
    fun referencesFor(name: String): List<String> {
        val wanted = name.trim().lowercase()
        return all().firstOrNull { it.name.lowercase() == wanted }?.references.orEmpty()
    }

    /**
     * Reads one asset file.
     *
     * The path has to be one this library has seen, so a caller cannot ask for something
     * outside the skill folders by guessing a path.
     */
    fun read(path: String): String? {
        val ctx = context ?: return null
        if (!path.startsWith("$ROOT/") || path.contains("..")) return null
        val known = all().any { path in it.files }
        if (!known) return null
        return try {
            ctx.assets.open(path).bufferedReader().use { it.readText() }
        } catch (_: Throwable) {
            null
        }
    }

    // -------------------------------------------------------------------------
    // Frontmatter
    // -------------------------------------------------------------------------

    private data class Parsed(val name: String, val description: String, val body: String)

    private fun parse(text: String): Parsed? {
        if (!text.trimStart().startsWith("---")) return null
        val end = text.indexOf("\n---", 3)
        if (end < 0) return null
        val head = text.substring(3, end)
        val body = text.substring(end + 4).trim()
        var name = ""
        var description = ""
        for (line in head.lines()) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim().lowercase()
            val value = line.substring(colon + 1).trim().trim('"', '\'')
            when (key) {
                "name" -> name = value
                "description" -> description = value
            }
        }
        if (name.isBlank() || description.isBlank()) return null
        return Parsed(name, description, body)
    }
}
