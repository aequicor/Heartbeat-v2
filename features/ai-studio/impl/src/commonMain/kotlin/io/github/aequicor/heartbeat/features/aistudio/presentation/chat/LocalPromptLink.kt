package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.domain.model.PromptSnippet

public data class LocalPromptLink(val label: String, val uri: String, val range: IntRange, val snippet: Boolean = false) {

    public companion object {

        public fun findIn(text: String): Sequence<LocalPromptLink> = Pattern.findAll(text).map { match ->
            val (label, wrapped, bare) = match.destructured
            LocalPromptLink(label.replace(Escape) { it.groupValues[1] }, wrapped.ifEmpty { bare }, match.range)
        }

        public fun findInComposer(text: String): Sequence<LocalPromptLink> =
            (findIn(text) + PromptSnippet.findIn(text).map { (range, snippet) ->
                LocalPromptLink(snippet.label, snippet.uri, range, snippet = true)
            }).sortedBy { it.range.first }

        private val Pattern = Regex(
            """(?<!\\)\[((?:\\.|[^\]\\\r\n])+)]\((?:<((?:file|content):[^>\r\n]+)>|((?:file|content):[^)\s]+))\)""",
            RegexOption.IGNORE_CASE,
        )
        private val Escape = Regex("""\\(.)""")
    }
}
