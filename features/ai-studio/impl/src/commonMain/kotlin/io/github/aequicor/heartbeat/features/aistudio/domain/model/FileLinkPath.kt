package io.github.aequicor.heartbeat.features.aistudio.domain.model

import okio.Buffer

internal object FileLinkPath {

    private val lineLocation = Regex(":[0-9]+(?::[0-9]+)?$")
    private val windowsDrive = Regex("^/?[A-Za-z]:(?:[/\\\\]|%2F|%5C)", RegexOption.IGNORE_CASE)

    fun withoutLocation(target: String): String {
        val path = target.substringBefore('#')
        if (path.startsWith("content:", ignoreCase = true)) return path
        val withoutQuery = path.substringBefore('?')
        if (withoutQuery.startsWith("file:", ignoreCase = true) && !withoutQuery.substringAfter(':').startsWith('/')) {
            return withoutQuery
        }
        return withoutQuery.replace(lineLocation, "")
    }

    fun isLocalReference(target: String): Boolean {
        if (target.any(Char::isISOControl)) return false
        val path = withoutLocation(target)
        return when {
            path.startsWith("file:", ignoreCase = true) || path.startsWith("content:", ignoreCase = true) ->
                path.substringAfter(':').isNotBlank()
            isAbsolute(path) -> true
            else -> isRelative(path) && (':' !in target.substringBefore('#').substringBefore('?') || path.any { it in "./\\" })
        }
    }

    fun isAbsolute(path: String): Boolean =
        (path.startsWith('/') && !path.startsWith("//")) ||
            path.startsWith("\\\\") || windowsDrive.containsMatchIn(path)

    fun isRelative(path: String): Boolean =
        path.isNotBlank() && !path.startsWith('/') && !path.startsWith('\\') &&
            path.none { it.isISOControl() || it == ':' }

    fun normalizeSeparators(path: String): String = path.replace('\\', '/').let {
        if (it.startsWith('/') && windowsDrive.containsMatchIn(it)) it.drop(1) else it
    }

    fun decode(path: String): String {
        if ('%' !in path) return path
        val bytes = Buffer()
        var start = 0
        while (start < path.length) {
            val encoded = path.indexOf('%', start).takeUnless { it < 0 } ?: path.length
            bytes.writeUtf8(path, start, encoded)
            if (encoded == path.length) break
            require(encoded + 2 < path.length)
            bytes.writeByte(path.substring(encoded + 1, encoded + 3).toInt(16))
            start = encoded + 3
        }
        return bytes.readByteArray().decodeToString(throwOnInvalidSequence = true)
    }
}
