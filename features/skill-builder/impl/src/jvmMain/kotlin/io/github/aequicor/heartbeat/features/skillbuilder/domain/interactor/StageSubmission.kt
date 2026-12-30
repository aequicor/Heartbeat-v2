package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ReplySubmission
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Adapt the tool object to the stage's existing reply format before handing it to the master. */
internal object StageSubmission {

    fun create(format: Format): ReplySubmission<String>? {
        val schema = format.submissionSchema() ?: return null
        val grades = mutableMapOf<Int, JsonObject>()
        return ReplySubmission(schema, format.instructions(), responseText = { it }) { raw ->
            require(!containsSecrets(raw)) { "Ответ содержит секретные данные." }
            val text = format.stageText(raw)
            val problem = format.problem(text)
            if (problem != null) {
                if (format == Format.Assessment) AssessmentResponse(text, listOf()).rememberGrades(grades)
                throw IllegalArgumentException(problem)
            }
            if (grades.isEmpty()) text else AssessmentResponse(text, listOf()).restoreGrades(grades, text)
        }
    }

    private fun Format.stageText(raw: String): String = when (this) {
        Format.Hypotheses, Format.Discussion -> {
            val fields = Json.parseToJsonElement(raw).jsonObject
            if (this == Format.Discussion && "reply" in fields) {
                fields.allowOnly("reply")
                require(!fields.textField("reply").isNullOrBlank()) { "Укажите непустую строку reply." }
                raw
            } else {
                fields.allowOnly("hypotheses")
                val items = fields["hypotheses"] as? JsonArray
                requireNotNull(items) { "Передайте массив в поле hypotheses." }
                require(this != Format.Discussion || items.size == 1) { "Ожидалась одна правка гипотезы." }
                items.toString()
            }
        }
        Format.Edits, Format.Files -> {
            CompilerEdits.Batch.checkSubmissionSize(raw)
            raw
        }
        else -> raw
    }

    private fun Format.instructions(): String {
        val shape = when (this) {
            Format.Hypotheses -> "Pass the complete array in the hypotheses field."
            Format.Discussion -> "Use either reply for a message or hypotheses for the single proposed edit."
            else -> "Pass the requested JSON object directly as the arguments."
        }
        return """
            Delivery for this stage: use the heartbeat submit tool instead of printing the final JSON.
            $shape Do not stringify the arguments. This delivery tool is allowed even for a tools-free review.
            If rejected, fix the indicated format issue and resubmit without repeating the task.
            After acceptance end the turn without duplicating the result. If submit is unavailable, return
            the original text format specified above. All other access and editing restrictions still apply.
        """.trimIndent()
    }
}
