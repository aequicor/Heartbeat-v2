package io.github.aequicor.heartbeat.features.aistudio.ui.components

/** Only the ambiguous single-letter marker needs an explicit interpretation.
 * Store a draft revision and marker offsets, never the user's actual message. */
internal class ComposerListChoices(private val store: ComposerListChoiceStore?, source: String) {
    private var previous = source
    private val choices = mutableMapOf<Int, ComposerListStyle>()
    private var saved = store?.read()

    init {
        restore(source)
    }

    private fun restore(source: String) {
        val data = saved.orEmpty().split(';')
        if (data.first() == source.revision()) {
            for (entry in data.drop(1)) {
                val offset = entry.substringBefore(':').toIntOrNull() ?: continue
                val style = ComposerListStyle.entries.firstOrNull { it.name == entry.substringAfter(':') }
                if (style != null && source.isAmbiguousAt(offset)) choices[offset] = style
            }
        }
    }

    fun set(source: String, line: Int, style: ComposerListStyle?) {
        update(source)
        if (style == null || !source.isAmbiguousAt(line)) choices.remove(line) else choices[line] = style
        save()
    }

    fun update(source: String): Map<Int, ComposerListStyle> {
        if (source == previous) return choices
        if (previous.isEmpty() && saved != null) {
            previous = source
            restore(source)
        }
        if (choices.isNotEmpty()) {
            val prefix = previous.commonPrefixWith(source).length
            val suffix = previous.length - previous.commonSuffixWith(source).length
            val delta = source.length - previous.length
            val shifted = mutableMapOf<Int, ComposerListStyle>()
            for ((line, style) in choices) {
                val target = when {
                    line >= suffix -> line + delta
                    line < prefix -> line
                    else -> continue
                }
                if (source.isAmbiguousAt(target)) shifted[target] = style
            }
            choices.clear()
            choices.putAll(shifted)
        }
        previous = source
        save()
        return choices
    }

    private fun save() {
        val record = if (choices.isEmpty()) null else buildString {
            append(previous.revision())
            for ((line, style) in choices) append(";$line:${style.name}")
        }
        if (record != saved) {
            store?.write?.invoke(record)
            saved = record
        }
    }
}

private fun String.revision() = "$length/${hashCode()}"

private fun String.isAmbiguousAt(line: Int): Boolean =
    line in indices && lineAt(line) == line && ComposerListItem.at(this, line)?.token.equals("i", ignoreCase = true)
