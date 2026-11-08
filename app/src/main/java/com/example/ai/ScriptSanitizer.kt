package com.example.ai

import org.json.JSONObject

/**
 * Cleans and checks whatever a model returns before it reaches Blender.
 * Fixes: markdown fences, <think> blocks, prose around the code, "\n" written as text
 * (the "whole script on one line" problem) and detects scripts that were cut off.
 */
object ScriptSanitizer {

    data class Report(
        val problems: List<String>,
        /** True when the script looks cut off (needs a continuation request). */
        val incomplete: Boolean,
        /** True when line breaks were lost (needs a re-format request). */
        val brokenLines: Boolean
    ) {
        val ok: Boolean get() = problems.isEmpty()
    }

    private val thinkBlock = Regex("<(think|thinking)>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
    private val fencedBlock = Regex("```[A-Za-z0-9_+-]*[ \\t]*\\r?\\n([\\s\\S]*?)```")
    private val openingFence = Regex("^\\s*```[A-Za-z0-9_+-]*[ \\t]*\\r?\\n")

    /** Returns clean Python source with real newlines. */
    fun clean(raw: String): String {
        var text = raw.replace("\r\n", "\n").replace("\r", "\n")
        text = thinkBlock.replace(text, "")

        val blocks = fencedBlock.findAll(text).map { it.groupValues[1] }.toList()
        text = when {
            blocks.isNotEmpty() -> blocks.maxByOrNull { it.length } ?: text
            openingFence.containsMatchIn(text) -> openingFence.replace(text, "").substringBefore("```")
            else -> text
        }

        text = unwrapJsonString(text.trim())
        text = restoreEscapedNewlines(text)
        text = dropLeadingProse(text)
        return text.trim()
    }

    /** Model answered {"code": "..."} or a quoted string. */
    private fun unwrapJsonString(text: String): String {
        if (text.startsWith("{") && text.contains("\"code\"")) {
            try {
                val code = JSONObject(text).optString("code", "")
                if (code.isNotBlank()) return code
            } catch (_: Exception) {
            }
        }
        return text
    }

    /** "import bpy\\nx = 1\\n..." written as literal backslash-n on one line. */
    private fun restoreEscapedNewlines(text: String): String {
        val realLines = text.count { it == '\n' }
        val literal = Regex("\\\\n").findAll(text).count()
        if (realLines <= 2 && literal >= 4) {
            return text
                .replace("\\r\\n", "\n")
                .replace("\\n", "\n")
                .replace("\\t", "    ")
                .replace("\\\"", "\"")
        }
        return text
    }

    private fun dropLeadingProse(text: String): String {
        val lines = text.split("\n")
        val first = lines.indexOfFirst {
            val t = it.trimStart()
            t.startsWith("import ") || t.startsWith("from ") || t.startsWith("#")
        }
        return if (first > 0) lines.drop(first).joinToString("\n") else text
    }

    /** Joins a continuation onto a cut-off script without duplicating overlap. */
    fun stitch(partial: String, continuation: String): String {
        val more = clean(continuation)
        if (more.isBlank()) return partial
        val tail = partial.lines().filter { it.isNotBlank() }.takeLast(3)
        val moreLines = more.lines().toMutableList()
        // If the model repeated the last lines, drop the repeated prefix.
        for (n in tail.size downTo 1) {
            val probe = tail.takeLast(n)
            val head = moreLines.filter { it.isNotBlank() }.take(n)
            if (probe.map { it.trim() } == head.map { it.trim() }) {
                var removed = 0
                while (removed < n && moreLines.isNotEmpty()) {
                    if (moreLines.first().isNotBlank()) removed++
                    moreLines.removeAt(0)
                }
                break
            }
        }
        return partial.trimEnd() + "\n" + moreLines.joinToString("\n")
    }

    fun inspect(code: String): Report {
        val problems = mutableListOf<String>()
        var incomplete = false
        var brokenLines = false
        val trimmed = code.trim()

        if (trimmed.isEmpty()) {
            return Report(listOf("empty script"), incomplete = true, brokenLines = false)
        }
        if (!trimmed.contains("bpy")) {
            problems += "no bpy usage found"
        }

        val lineCount = trimmed.lines().count { it.isNotBlank() }
        if (lineCount < 6 && trimmed.length > 400) {
            problems += "line breaks were lost ($lineCount lines for ${trimmed.length} chars)"
            brokenLines = true
        }

        val scan = scan(trimmed)
        if (scan.depth != 0) {
            problems += "unbalanced brackets (depth ${scan.depth})"
            if (scan.depth > 0) incomplete = true
        }
        if (scan.openTriple) {
            problems += "unterminated triple-quoted string"
            incomplete = true
        }
        if (scan.badString) {
            problems += "unterminated string literal"
        }

        val last = trimmed.lines().last { it.isNotBlank() }.trimEnd()
        if (last.endsWith(",") || last.endsWith("(") || last.endsWith("[") ||
            last.endsWith("{") || last.endsWith("=") || last.endsWith("\\") ||
            last.endsWith("+") || last.endsWith("*") || last.endsWith(" and") || last.endsWith(" or")
        ) {
            problems += "last line ends mid-statement"
            incomplete = true
        }
        if (last.trimStart().startsWith("def ") || last.trimStart().startsWith("for ") ||
            last.trimStart().startsWith("if ") || last.trimStart().startsWith("while ")
        ) {
            if (last.endsWith(":")) {
                problems += "last line opens a block that has no body"
                incomplete = true
            }
        }
        return Report(problems, incomplete, brokenLines)
    }

    private data class Scan(val depth: Int, val openTriple: Boolean, val badString: Boolean)

    private fun scan(code: String): Scan {
        var depth = 0
        var i = 0
        val n = code.length
        var triple: String? = null
        var quote: Char? = null
        var bad = false
        while (i < n) {
            val c = code[i]
            if (triple != null) {
                if (code.startsWith(triple, i)) {
                    i += 3
                    triple = null
                } else if (c == '\\') {
                    i += 2
                } else {
                    i++
                }
                continue
            }
            if (quote != null) {
                when {
                    c == '\\' -> i += 2
                    c == quote -> {
                        quote = null
                        i++
                    }
                    c == '\n' -> {
                        bad = true
                        quote = null
                        i++
                    }
                    else -> i++
                }
                continue
            }
            when (c) {
                '#' -> {
                    while (i < n && code[i] != '\n') i++
                }
                '\'', '"' -> {
                    if (code.startsWith("$c$c$c", i)) {
                        triple = "$c$c$c"
                        i += 3
                    } else {
                        quote = c
                        i++
                    }
                }
                '(', '[', '{' -> {
                    depth++
                    i++
                }
                ')', ']', '}' -> {
                    depth--
                    i++
                }
                else -> i++
            }
        }
        return Scan(depth, triple != null, bad)
    }

    /** First balanced {...} object in the text that parses as JSON, or null. */
    fun extractJsonObject(text: String): String? {
        val cleaned = thinkBlock.replace(text, "")
        var start = cleaned.indexOf('{')
        while (start >= 0) {
            var depth = 0
            var inStr = false
            var i = start
            while (i < cleaned.length) {
                val c = cleaned[i]
                if (inStr) {
                    if (c == '\\') i++ else if (c == '"') inStr = false
                } else {
                    when (c) {
                        '"' -> inStr = true
                        '{' -> depth++
                        '}' -> {
                            depth--
                            if (depth == 0) {
                                val candidate = cleaned.substring(start, i + 1)
                                try {
                                    JSONObject(candidate)
                                    return candidate
                                } catch (_: Exception) {
                                    break
                                }
                            }
                        }
                    }
                }
                i++
            }
            start = cleaned.indexOf('{', start + 1)
        }
        return null
    }
}
