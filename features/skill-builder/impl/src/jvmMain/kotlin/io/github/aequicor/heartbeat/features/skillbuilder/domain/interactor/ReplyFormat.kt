package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ReplyCorrection
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.SerializationException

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
        "Ожидался JSON-объект с массивом criteria. Проверьте поля title, levels, weight и gate."
    }
    Format.Discussion -> if (discussionAnswer(text) != null) null else hypothesisFormatProblem(text)
    Format.Hypotheses -> hypothesisFormatProblem(text)
    Format.Assessment, Format.Regressions ->
        AssessmentResponse(text, listOf()).formatProblem(this == Format.Regressions)
    Format.Command -> commandProblem(text)
    Format.Files, Format.Edits -> CompilerEdits.Batch.formatProblem(text, this == Format.Files)
}

private fun commandProblem(text: String): String? = try {
    WizardAgentProtocol.checkFormat(text)
    null
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (invalid: IllegalArgumentException) {
    invalid.message ?: "Ожидался JSON-объект команды."
}

internal fun replyCorrection(): ReplyCorrection = ReplyCorrection(Reply::correctFormat)

private const val Corrections = 2

/** The caller owns the session. Only the corrected text replaces the previous answer. */
internal suspend fun Reply.correctFormat(
    format: Format,
    request: suspend (Int, String) -> Reply,
): Reply {
    var answer = this
    repeat(Corrections) { index ->
        val problem = format.problem(answer.text) ?: return answer
        val next = request(
            index + 1,
            "Correct only the format of your last answer. $problem " +
                "Return the complete corrected JSON according to the original response contract. " +
                "Preserve the content and evidence. No Markdown fences, commentary, tools, edits or new actions. " +
                "Do not repeat the task.",
        )
        answer = next.copy(
            artifacts = answer.artifacts + next.artifacts,
            illustrations = (answer.illustrations + next.illustrations).distinct(),
            charge = next.charge.takeIf { it.amount != null } ?: answer.charge,
        )
    }
    val problem = format.problem(answer.text)
    check(problem == null) { "После двух исправлений ответ по-прежнему некорректен. $problem" }
    return answer
}
