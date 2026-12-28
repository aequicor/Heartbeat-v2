package io.github.aequicor.heartbeat.features.aistudio.ui.components

/** Only the literal Markdown marker is stored in or sent with a message. */
internal enum class ComposerListStyle(val title: String, val sample: String, val delimiter: Char = '.') {
    Decimal("Арабские", "1. 2. 3."),
    Latin("Латинские", "a) b) c)", ')'),
    LatinUpper("Латинские прописные", "A. B. C."),
    Russian("Кириллица", "а) б) в)", ')'),
    Roman("Римские", "i. ii. iii."),
    RomanUpper("Римские прописные", "I. II. III."),
    Path("Числовая иерархия", "1. 1.1. 1.1.1."),
    Bullet("Маркеры", "• ◦ ▪"),
    Task("Задачи", "☐ ☑");

    val isRoman get() = this == Roman || this == RomanUpper
    val ordered get() = this != Bullet && this != Task

    fun format(number: Int): String? {
        if (number <= 0) return null
        return when (this) {
            Decimal, Path -> number.toString().takeIf { it.length <= MaxDigits }
            Latin -> alphabetic(number, LatinAlphabet)
            LatinUpper -> alphabetic(number, LatinAlphabet).uppercase()
            Russian -> alphabetic(number, RussianAlphabet)
            Roman -> roman(number)?.lowercase()
            RomanUpper -> roman(number)
            Bullet, Task -> "-"
        }
    }

    fun parse(value: String): Int? {
        val parsed = when (this) {
            Decimal, Path -> value.substringAfterLast('.').toIntOrNull()
            Latin, LatinUpper -> alphabetIndex(value.lowercase(), LatinAlphabet)
            Russian -> alphabetIndex(value.lowercase(), RussianAlphabet)
            Roman, RomanUpper -> romanIndex(value)
            else -> null
        }
        return parsed?.takeIf { it > 0 }
    }

    companion object {
        fun automatic(level: Int): ComposerListStyle = when (level % Cycle) {
            0 -> Decimal
            1 -> Russian
            else -> Roman
        }

        fun detect(token: String): ComposerListStyle? {
            val first = token.firstOrNull() ?: return null
            val upper = first.isUpperCase()
            return when {
                first.isDigit() -> if ('.' in token) Path else Decimal
                first.lowercaseChar() in RussianAlphabet -> Russian
                first.lowercaseChar() !in LatinAlphabet -> null
                romanIndex(token) != null -> if (upper) RomanUpper else Roman
                upper -> LatinUpper
                else -> Latin
            }
        }
    }
}

private const val Cycle = 3
private const val MaxDigits = 9
private const val RomanMaximum = 3999
private const val LatinAlphabet = "abcdefghijklmnopqrstuvwxyz"
private const val RussianAlphabet = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя"

private fun alphabetic(number: Int, alphabet: String): String = buildString {
    var value = number
    while (value > 0) {
        value--
        append(alphabet[value % alphabet.length])
        value /= alphabet.length
    }
}.reversed()

private fun alphabetIndex(value: String, alphabet: String): Int? {
    var result = 0L
    for (letter in value) {
        val index = alphabet.indexOf(letter)
        result = result * alphabet.length + index + 1
        if (index < 0 || result > Int.MAX_VALUE) return null
    }
    return result.toInt()
}

private val RomanParts = listOf(
    1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L",
    40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I",
)

private fun roman(value: Int): String? {
    if (value !in 1..RomanMaximum) return null
    return buildString {
        var remainder = value
        for ((amount, letters) in RomanParts) {
            while (remainder >= amount) {
                append(letters)
                remainder -= amount
            }
        }
    }
}

private fun romanIndex(value: String): Int? {
    val upper = value.uppercase()
    var offset = 0
    var result = 0
    for ((amount, letters) in RomanParts) {
        while (upper.startsWith(letters, offset)) {
            offset += letters.length
            result += amount
        }
    }
    return result.takeIf { offset == upper.length && roman(it) == upper }
}
