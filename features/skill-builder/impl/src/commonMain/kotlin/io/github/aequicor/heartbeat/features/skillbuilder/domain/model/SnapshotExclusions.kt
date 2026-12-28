package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/** Literal paths stay root-relative. Globs match directories and everything below them. */
internal class SnapshotExclusions(val rules: Set<String>) {

    private val literals = rules.filterNot(::isPattern)
    private val patterns = rules.filter(::isPattern).map {
        if ('/' in it) it.split('/') else listOf("**", it)
    }

    fun excludes(path: String, directory: Boolean): Boolean {
        if (literals.any { path == it || path.startsWith("$it/") }) return true
        return patterns.isNotEmpty() && !isProtected(path) && matchesPattern(path, directory)
    }

    private fun matchesPattern(path: String, directory: Boolean): Boolean {
        val parts = path.split('/')
        val depth = if (directory) parts.size else parts.lastIndex
        return patterns.any { pattern ->
            matches(pattern.size, depth, prefix = true, star = { pattern[it] == "**" }) { p, i ->
                matchesName(pattern[p], parts[i])
            }
        }
    }

    fun overlaps(path: String): Boolean =
        path in rules || literals.any { path.startsWith("$it/") || it.startsWith("$path/") } ||
            (!isPattern(path) && excludes(path, directory = true))

    private fun matchesName(pattern: String, name: String): Boolean =
        matches(pattern.length, name.length, prefix = false, star = { pattern[it] == '*' }) { p, i ->
            pattern[p] == '?' || pattern[p] == name[i]
        }

    // '*' consumes characters within a name, '**' consumes complete directory components.
    // Retry only the latest star, without recursive backtracking.
    private inline fun matches(
        size: Int,
        limit: Int,
        prefix: Boolean,
        star: (Int) -> Boolean,
        equal: (Int, Int) -> Boolean,
    ): Boolean {
        var p = 0
        var i = 0
        var wildcard = -1
        var retry = 0
        while (p < size || (!prefix && i < limit)) {
            when {
                p < size && star(p) -> {
                    wildcard = p++
                    retry = i
                }
                p < size && i < limit && equal(p, i) -> {
                    p++
                    i++
                }
                wildcard >= 0 && retry < limit -> {
                    p = wildcard + 1
                    i = ++retry
                }
                else -> return false
            }
        }
        return true
    }

    companion object {

        fun isPattern(path: String): Boolean = '*' in path || '?' in path

        fun normalize(raw: String): String {
            val path = raw.trim().replace('\\', '/').trimEnd('/')
            check(path.none(Char::isISOControl) && ':' !in path && !path.startsWith('!') &&
                path.split('/').none { it.isEmpty() || it == "." || it == ".." }
            ) { "Укажите путь от корня проекта без переходов в родительские папки." }
            check(!isProtected(path)) { "Нельзя исключить AGENTS.md, skills или .heartbeat из снимка мастера." }
            check(path.any { it != '*' && it != '?' && it != '/' }) {
                "Уточните шаблон, чтобы он не исключал все папки проекта."
            }
            return path
        }

        private fun isProtected(path: String): Boolean =
            path == "AGENTS.md" || path == "skills" || path.startsWith("skills/") ||
                path == ".heartbeat" || path.startsWith(".heartbeat/")
    }
}
