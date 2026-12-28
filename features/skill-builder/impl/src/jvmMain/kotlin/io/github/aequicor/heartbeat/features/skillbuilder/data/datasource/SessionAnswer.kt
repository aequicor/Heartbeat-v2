package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.AgentMessage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.UserMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Free text uses the last visible reply. ACP can deliver a single JSON value under several message ids. */
internal fun SessionState.visibleAnswer(format: Format = Format.Text): String {
    val turn = messages.items.asReversed().asSequence().takeWhile { it !is UserMessage }
    val combined = if (format == Format.Text) null else {
        val parts = turn.takeWhile { it is AgentMessage }.filterIsInstance<AgentMessage>()
            .filterNot { it.reasoning }.map { it.textContent() }.toList().asReversed()
        parts.checkTurnFailure()
        parts.joinedAnswer(format)
    }
    val text = combined ?: turn.filterIsInstance<AgentMessage>().filterNot { it.reasoning }
        .map { it.textContent() }.firstOrNull { it.isNotBlank() }.orEmpty()
    return text.redactSecrets()
}

/** Some ACP bridges finish the turn normally but deliver the provider failure as the final message. */
private fun List<String>.checkTurnFailure() {
    val start = indexOfLast {
        val prefix = it.trimStart().take(TurnFailure.length)
        prefix.isNotEmpty() && TurnFailure.startsWith(prefix)
    }
    if (start < 0) return
    val notice = subList(start, size).joinToString("").trim()
    if (notice.startsWith(TurnFailure) && notice.endsWith("]") && IncompleteReply in notice) {
        val reason = notice.removePrefix(TurnFailure).substringBefore(IncompleteReply).trim()
        if ("unsupported_parameter" in reason && "input_image" in reason && "function_call_output" in reason) {
            error(
                "Провайдер отклонил изображение в результате вызова инструмента (unsupported_parameter). " +
                    "В function_call_output поддерживается только текст. Передача input_image недоступна.",
            )
        }
        error("Движок не завершил запрос. ${reason.redactSecrets().take(FailureDetailLimit)}")
    }
}

private const val TurnFailure = "[Turn failed:"
private const val IncompleteReply = "This reply was not completed"
private const val FailureDetailLimit = 300

private fun AgentMessage.textContent(): String =
    content.filterIsInstance<SessionContent.Text>().joinToString("") { it.text }

/** Never stitch across an action or promote a fenced example to a wizard command. */
private fun List<String>.joinedAnswer(format: Format): String? {
    if (size < 2) return null
    // The strict command decoder checks the entire unmodified message, including duplicate keys and depth.
    return if (format == Format.Command) joinToString("") else {
        val parts = dropWhile { it.trimStart().firstOrNull() !in JsonOpeners }
        val joined = parts.joinToString("").trim()
        val json = joined.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val value = try {
            Json.parseToJsonElement(json)
        } catch (_: SerializationException) {
            null
        }
        json.takeIf { format.accepts(value, it) }
    }
}

private val JsonOpeners = setOf('{', '[', '`')

private fun Format.accepts(value: JsonElement?, text: String): Boolean {
    val fields = (value as? JsonObject)?.keys.orEmpty()
    return when (this) {
        Format.Hypotheses -> value is JsonArray
        Format.Exclusions -> "paths" in fields
        Format.Criteria -> "criteria" in fields
        Format.Edits -> "edits" in fields
        Format.Files -> "files" in fields
        Format.Assessment, Format.Regressions -> "rows" in fields || "regressions" in fields
        // Keep a malformed edit together. Its tail alone could be mistaken for a plain-text answer.
        Format.Discussion -> text.startsWith('[') || text.startsWith('{')
        Format.Command, Format.Text -> false
    }
}
