package io.github.aequicor.heartbeat.features.aistudio.domain.model

internal object ChatPrompt {

    fun title(text: String, firstAttachment: String? = null): String {
        val snippets = PromptSnippet.findIn(text).toList()
        val request = StringBuilder(text)
        for ((range, _) in snippets.asReversed()) request.deleteRange(range.first, range.last + 1)
        val title = request.toString().trim().lineSequence().first().take(TitleLimit)
        return title.ifBlank {
            requireNotNull(firstAttachment ?: snippets.firstOrNull()?.second?.label) {
                "A message needs text or an attachment"
            }
        }
    }

    fun displayTitle(title: String): String {
        val first = PromptSnippet.entries.firstOrNull { title.startsWith(it.token) } ?: return title
        val request = title.removePrefix(first.token).trimStart()
        return request.ifBlank { first.label }
    }

    private const val TitleLimit = 48

    fun canSend(text: String, hasAttachments: Boolean, hasActiveTurn: Boolean): Boolean =
        !hasActiveTurn && (text.isNotBlank() || hasAttachments)
}
