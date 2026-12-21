package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.QuestionnaireAnswer
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest as Request

private fun SessionState.permission(id: String) =
    (status as? SessionStatus.AwaitingPermission)?.requests?.distinct()?.singleOrNull { it.requestId == id }

internal fun SessionState.responseEvent(
    request: Request,
    option: String,
    values: Map<String, List<String>>,
): SessionEvent? {
    val permission = permission(request.id)
    return if (permission != null) {
        when {
            option == request.allowOnce && permission.options.any { it.id == option && it.kind == "allow_once" } ->
                SessionEvent.AnswerPermission(request.id, option)
            option == "cancel" -> SessionEvent.CancelPermission(request.id)
            permission.options.any { it.id == option && it.kind == "reject_once" } ->
                SessionEvent.AnswerPermission(request.id, option)
            else -> null
        }
    } else {
        questionnaires.firstOrNull { it.id == request.id }?.let { question ->
            SessionEvent.AnswerQuestionnaire(question.id, question.answer(option, values))
        }
    }
}

private fun SessionQuestionnaire.answer(option: String, values: Map<String, List<String>>): QuestionnaireAnswer =
    if (option == "decline") QuestionnaireAnswer.Decline else {
        val answers = mutableMapOf<String, QuestionnaireAnswer.Value>()
        for (field in fields) {
            val selected = values[field.id].orEmpty().filter { it.isNotBlank() }
            if (selected.isNotEmpty() || field.required) {
                answers[field.id] = checkNotNull(field.toAnswer(selected)) {
                    "Проверьте ответ на вопрос «${field.title}»"
                }
            }
        }
        QuestionnaireAnswer.Accept(answers)
    }

private fun SessionQuestionnaire.Field.toAnswer(values: List<String>): QuestionnaireAnswer.Value? {
    val text = values.singleOrNull()
    return when (type) {
        SessionQuestionnaire.Type.Text -> text?.takeIf {
            it.length in (minLength ?: 0)..(maxLength ?: Int.MAX_VALUE)
        }?.let(QuestionnaireAnswer.Value::Text)
        SessionQuestionnaire.Type.Choice -> text?.takeIf { freeText || accepts(it) }
            ?.let(QuestionnaireAnswer.Value::Text)
        SessionQuestionnaire.Type.MultiChoice -> multiple(values)
        SessionQuestionnaire.Type.Boolean -> text?.toBooleanStrictOrNull()?.let(QuestionnaireAnswer.Value::Flag)
        SessionQuestionnaire.Type.Integer -> integer(text)
        SessionQuestionnaire.Type.Number -> number(text)
    }
}

private fun SessionQuestionnaire.Field.accepts(value: String): Boolean = options.any { it.value == value }

private fun SessionQuestionnaire.Field.multiple(values: List<String>): QuestionnaireAnswer.Value? = values.takeIf {
    it.size.toLong() in (minItems ?: 1L)..(maxItems ?: Long.MAX_VALUE) && it.all { value -> freeText || accepts(value) }
}?.let(QuestionnaireAnswer.Value::Choices)

private fun SessionQuestionnaire.Field.integer(text: String?): QuestionnaireAnswer.Value? =
    text?.trim()?.toLongOrNull()?.takeIf {
        it in (minInteger ?: Long.MIN_VALUE)..(maxInteger ?: Long.MAX_VALUE)
    }?.let(QuestionnaireAnswer.Value::Integer)

private fun SessionQuestionnaire.Field.number(text: String?): QuestionnaireAnswer.Value? =
    text?.trim()?.toDoubleOrNull()?.takeIf {
        it.isFinite() && it in (minNumber ?: -Double.MAX_VALUE)..(maxNumber ?: Double.MAX_VALUE)
    }?.let(QuestionnaireAnswer.Value::Number)
