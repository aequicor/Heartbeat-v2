package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.annotations.UnstableApi
import com.agentclientprotocol.model.ElicitationAction
import com.agentclientprotocol.model.ElicitationContentValue
import com.agentclientprotocol.model.SessionUpdate
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire.Field
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire.Option
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire.Type
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

private const val QwenUserQuestionKind = "user_question"
private const val QwenAskToolName = "ask_user_question"

/** Qwen Code ships ask_user_question as a permission request with the questions in the tool call meta. */
internal fun SessionUpdate.ToolCallUpdate.questionFields(): List<Field> {
    val meta = _meta as? JsonObject
    val rawQuestions = (rawInput as? JsonObject)?.get("questions")
    val source = when {
        meta?.string("qwenInteractionKind") == QwenUserQuestionKind -> meta["qwenQuestions"] ?: rawQuestions
        meta?.string("toolName") == QwenAskToolName -> rawQuestions
        else -> null
    }
    val questions = source as? JsonArray ?: return emptyList()
    val fields = questions.mapIndexedNotNull { index, question ->
        (question as? JsonObject)?.toField(index.toString())
    }
    return if (fields.size == questions.size) fields else emptyList()
}

private fun JsonObject.toField(id: String): Field? {
    val title = string("question")?.takeIf(String::isNotBlank) ?: return null
    val options = (get("options") as? JsonArray)?.mapNotNull { element ->
        (element as? JsonObject)?.string("label")?.takeIf(String::isNotBlank)?.let { label -> Option(label, label) }
    } ?: return null
    if (options.isEmpty()) return null
    val multiple = get("multiSelect")?.jsonPrimitive?.booleanOrNull == true
    // Qwen не присылает признак обязательности, и пустой ответ для него допустим.
    return Field(
        id, title, string("header")?.takeIf(String::isNotBlank), required = false,
        type = if (multiple) Type.MultiChoice else Type.Choice,
        options = options, freeText = true,
    )
}

@OptIn(UnstableApi::class)
internal fun ElicitationAction.Accept.answerStrings(): Map<String, String> =
    content.orEmpty().mapValues { (_, value) ->
        when (value) {
            is ElicitationContentValue.StringValue -> value.value
            is ElicitationContentValue.StringArrayValue -> value.value.joinToString(", ")
            is ElicitationContentValue.BooleanValue -> value.value.toString()
            is ElicitationContentValue.IntegerValue -> value.value.toString()
            is ElicitationContentValue.NumberValue -> value.value.toString()
        }
    }
