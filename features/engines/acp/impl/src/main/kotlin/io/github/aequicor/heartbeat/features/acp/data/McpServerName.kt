package io.github.aequicor.heartbeat.features.acp.data

import java.text.Normalizer

internal const val HeartbeatMcpServerName: String = "heartbeat"

private const val MaxMcpServerNameLength = 32
private const val FallbackIdLength = 8
private const val FirstDuplicateSuffix = 2

private val invalidMcpServerNameCharacters = Regex("[^a-z0-9]+")
private val combiningMarks = Regex("\\p{M}+")

private val cyrillicToLatin = mapOf(
    'а' to "a",
    'б' to "b",
    'в' to "v",
    'г' to "g",
    'д' to "d",
    'е' to "e",
    'ё' to "yo",
    'ж' to "zh",
    'з' to "z",
    'и' to "i",
    'й' to "y",
    'к' to "k",
    'л' to "l",
    'м' to "m",
    'н' to "n",
    'о' to "o",
    'п' to "p",
    'р' to "r",
    'с' to "s",
    'т' to "t",
    'у' to "u",
    'ф' to "f",
    'х' to "kh",
    'ц' to "ts",
    'ч' to "ch",
    'ш' to "sh",
    'щ' to "shch",
    'ъ' to "",
    'ы' to "y",
    'ь' to "",
    'э' to "e",
    'ю' to "yu",
    'я' to "ya",
    'і' to "i",
    'ї' to "yi",
    'є' to "ye",
    'ґ' to "g",
    'ў' to "u",
)

/**
 * Turns the registered MCP name into the ASCII server namespace accepted by ACP agents.
 * The result is lowercase, hyphen-separated, at most 32 characters, and never empty.
 */
internal fun mcpServerName(registeredName: String, fallbackId: String): String {
    val slug = transliterate(registeredName.lowercase())
        .let { Normalizer.normalize(it, Normalizer.Form.NFKD) }
        .replace(combiningMarks, "")
        .replace(invalidMcpServerNameCharacters, "-")
        .trim('-')
        .take(MaxMcpServerNameLength)
        .trimEnd('-')
    return slug.ifEmpty { fallbackMcpServerName(fallbackId) }
}

/** Keeps server names unique within one session while preserving the 32-character limit. */
internal fun uniqueMcpServerName(base: String, usedNames: Set<String>): String {
    if (base !in usedNames) return base
    var index = FirstDuplicateSuffix
    while (true) {
        val suffix = "-$index"
        val candidate = base.take(MaxMcpServerNameLength - suffix.length).trimEnd('-') + suffix
        if (candidate !in usedNames) return candidate
        index++
    }
}

private fun transliterate(value: String): String = buildString(value.length) {
    value.forEach { character ->
        append(cyrillicToLatin[character] ?: character.toString())
    }
}

private fun fallbackMcpServerName(id: String): String {
    val suffix = id.filter { it.isLetterOrDigit() }.take(FallbackIdLength)
    return if (suffix.isEmpty()) "mcp" else "mcp-$suffix"
}
