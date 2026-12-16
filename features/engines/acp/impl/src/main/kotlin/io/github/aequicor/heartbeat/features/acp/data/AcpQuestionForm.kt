package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.annotations.UnstableApi
import com.agentclientprotocol.model.ElicitationAction
import com.agentclientprotocol.model.ElicitationContentValue
import com.agentclientprotocol.model.PermissionOptionId
import com.agentclientprotocol.model.PermissionOptionKind
import com.agentclientprotocol.model.RequestPermissionOutcome
import com.agentclientprotocol.model.RequestPermissionRequest
import com.agentclientprotocol.model.SessionUpdate
import com.agentclientprotocol.model.ToolKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire.Field
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire.Option
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire.Type
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

private const val AskTool = "ask_user_question"
private val QuestionInputs = setOf("questions", "metadata")
private val QuestionKinds = setOf(null, ToolKind.THINK, ToolKind.OTHER)
private val PreviousKinds = setOf(null, ToolCallKind.THINK, ToolCallKind.OTHER)

/** Qwen embeds questions in session/request_permission and indexes the answers from zero. */
internal class AcpQuestionForm(
    val fields: List<Field>,
    private val submit: PermissionOptionId,
    private val decline: PermissionOptionId,
) {

    @OptIn(UnstableApi::class)
    fun reply(action: ElicitationAction): PermissionReply = when (action) {
        ElicitationAction.Cancel -> PermissionReply(RequestPermissionOutcome.Cancelled)
        ElicitationAction.Decline -> PermissionReply(RequestPermissionOutcome.Selected(decline))
        is ElicitationAction.Accept -> {
            val answers = fields.associate { field ->
                val value = when (val answer = action.content?.get(field.id)) {
                    is ElicitationContentValue.StringValue -> answer.value
                    is ElicitationContentValue.StringArrayValue -> answer.value.joinToString(", ")
                    else -> ""
                }
                field.id to value
            }
            if (answers.values.any(String::isBlank)) PermissionReply(RequestPermissionOutcome.Cancelled)
            else PermissionReply(RequestPermissionOutcome.Selected(submit), answers)
        }
    }
}

internal fun RequestPermissionRequest.questionForm(): AcpQuestionForm? {
    val submit = options.singleOrNull { it.kind == PermissionOptionKind.ALLOW_ONCE }
    val decline = options.singleOrNull { it.kind == PermissionOptionKind.REJECT_ONCE }
    val fields = toolCall.questionData()?.fields()
    val unique = options.distinctBy { it.optionId }.size == options.size
    val offered = submit != null && decline != null && unique
    return if (fields != null && offered) AcpQuestionForm(fields, submit.optionId, decline.optionId) else null
}

internal fun SessionTimelineItem.ToolCall.isQuestionOnly(): Boolean =
    kind in PreviousKinds && command == null && inputPath == null && paths.isEmpty() && output.isEmpty()

private fun SessionUpdate.ToolCallUpdate.questionData(): JsonArray? {
    val meta = _meta as? JsonObject ?: return null
    val input = rawInput as? JsonObject
    val noAction = kind in QuestionKinds && locations.isNullOrEmpty() && content.isNullOrEmpty()
    val clean = rawInput == null || rawInput == JsonNull || input?.keys?.all { it in QuestionInputs } == true
    return if (noAction && clean && meta.isUserQuestion()) {
        (meta["qwenQuestions"] ?: input?.get("questions")) as? JsonArray
    } else null
}

private fun JsonObject.isUserQuestion(): Boolean {
    val tool = string("toolName")
    val interaction = string("qwenInteractionKind")
    val marked = tool == AskTool || interaction == "user_question"
    val validTool = "toolName" !in this || tool == AskTool
    val validInteraction = "qwenInteractionKind" !in this || interaction == "user_question"
    return marked && validTool && validInteraction
}

private fun JsonArray.fields(): List<Field>? {
    val fields = mapIndexedNotNull { index, item -> (item as? JsonObject)?.field(index) }
    return fields.takeIf { it.isNotEmpty() && it.size == size }
}

private fun JsonObject.field(index: Int): Field? {
    val title = text("question")
    val options = (get("options") as? JsonArray)?.choices()
    if (title == null || options == null) return null
    val multiple = (get("multiSelect") as? JsonPrimitive)?.booleanOrNull == true
    return Field(
        index.toString(), title, text("header"), required = true,
        type = if (multiple) Type.MultiChoice else Type.Choice, options = options, freeText = true,
    )
}

private fun JsonArray.choices(): List<Option>? {
    val choices = mapNotNull { item ->
        val option = item as? JsonObject ?: return@mapNotNull null
        val label = option.text("label") ?: return@mapNotNull null
        val description = option.text("description")
        Option(label, if (description == null) label else "$label — $description")
    }
    return choices.takeIf { it.isNotEmpty() && it.size == size && it.distinctBy(Option::value).size == size }
}

private fun JsonObject.text(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(String::isNotBlank)
