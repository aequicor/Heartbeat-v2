package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ReplyCorrection
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ReplySubmission
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject

/** Shape checks only. Never attempt to fix access, workspace, transport or business failures. */
internal fun Format.problem(text: String): String? = when {
    this == Format.Text || containsSecrets(text) -> null
    text.isBlank() -> "В завершённом ответе нет текста. Верните запрошенный JSON."
    else -> validateShape(text)
}

private fun Format.validateShape(text: String): String? = when (this) {
    Format.Text -> null
    Format.Exclusions -> PreparationResponse.formatProblem(text)
    Format.Criteria -> try {
        CriteriaResponse.formatProblem(text)
    } catch (_: SerializationException) {
        "Ожидался JSON-объект с массивом criteria. Укажите title строкой, levels массивом строк, " +
            "weight числом, gate целым числом или null. Числа передавайте без кавычек."
    }
    Format.Discussion -> if (discussionAnswer(text) != null) null else hypothesisFormatProblem(text)
    Format.Hypotheses -> hypothesisFormatProblem(text)
    Format.Assessment, Format.Regressions ->
        AssessmentResponse(text, listOf()).formatProblem(this == Format.Regressions)
    Format.Command -> commandProblem(text)
    Format.Files, Format.Edits -> CompilerEdits.Batch.formatProblem(text, this == Format.Files)
}

private fun commandProblem(text: String): String? = try {
    if (!WizardJson.isPlainAnswer(text)) WizardAgentProtocol.checkFormat(text)
    null
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (invalid: IllegalArgumentException) {
    invalid.message ?: "Ожидался JSON-объект команды."
}

internal fun replyCorrection(): ReplyCorrection = object : ReplyCorrection {

    override fun submission(format: Format): ReplySubmission<String>? = StageSubmission.create(format)

    override suspend fun correct(first: Reply, format: Format, request: suspend (Int, String) -> Reply): Reply =
        first.correctFormat(format, request)
}

private const val Corrections = 2

/** The caller owns the session. Only the corrected text replaces the previous answer. */
internal suspend fun Reply.correctFormat(
    format: Format,
    request: suspend (Int, String) -> Reply,
): Reply {
    var answer = this
    val grades = mutableMapOf<Int, JsonObject>()
    var repeated = false
    for (index in 0..Corrections) {
        // Repair a misquoted tool name once. Unverified checks need a real turn with tools, not more JSON edits.
        val problem = format.problem(answer.text) ?: if (index == 0) answer.attemptProblem(format) else null
        if (problem == null) break
        check(index < Corrections) { "После двух исправлений ответ по-прежнему некорректен. $problem" }
        if (format == Format.Assessment) AssessmentResponse(answer.text, listOf()).rememberGrades(grades)
        val reminder = if (repeated) "Your previous reply was identical. Fix the indicated error. " else ""
        val next = request(
            index + 1,
            reminder + "Correct only the format of your last answer. $problem " +
                "Return the complete corrected JSON according to the original response contract. " +
                "Preserve the content and evidence. No Markdown fences, commentary, tools, edits or new actions. " +
                "Do not repeat the task.",
        )
        repeated = next.text == answer.text
        answer = next.copy(
            assessmentActions = assessmentActions,
            artifacts = answer.artifacts + next.artifacts,
            illustrations = (answer.illustrations + next.illustrations).distinct(),
            charge = next.charge.takeIf { it.amount != null } ?: answer.charge,
        )
    }
    return if (grades.isEmpty()) answer else {
        val report = AssessmentResponse(answer.text, listOf())
        answer.copy(text = report.restoreGrades(grades, answer.text))
    }
}

private fun Reply.attemptProblem(format: Format): String? {
    if (format != Format.Assessment || assessmentActions.isEmpty() || containsSecrets(text)) return null
    return AssessmentResponse(text, listOf()).attemptProblem(assessmentActions)
}
