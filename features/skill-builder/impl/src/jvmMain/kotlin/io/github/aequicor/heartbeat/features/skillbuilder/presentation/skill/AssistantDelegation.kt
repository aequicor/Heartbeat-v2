package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** A delegated turn is sequential and shares the parent's cancellation and read-only access policy. */
internal class AssistantDelegation(private val publish: (ExecutionResult.Activity) -> Unit) {

    @Volatile
    private var active: Subagent? = null

    fun capture(event: ExecutionResult.Activity): Boolean {
        val child = active ?: return false
        if (event.kind == "message" && event.title.isNotBlank()) {
            val current = child.withAnswer(event.title.redactSecrets())
            active = current
            publish(current.event(AssistantPhase))
        }
        return true
    }

    suspend fun run(task: String, analyze: suspend () -> String): String {
        val assignment = task.redactSecrets()
        val child = Subagent(
            id = Uuid.random().toString(),
            title = assignment.lineSequence().first().take(TitleLimit),
            description = assignment,
            activity = Subagent.Activity.Running,
        )
        active = child
        publish(child.event(AssistantPhase))
        try {
            val answer = runCatching { analyze().redactSecrets() }.rethrowCancellation().getOrElse { failure ->
                val reason = failure.message?.redactSecrets() ?: "Нет ответа субагента"
                val failed = child.withAnswer(reason).copy(activity = Subagent.Activity.Failed)
                publish(failed.event(AssistantPhase))
                throw failure
            }
            currentCoroutineContext().ensureActive()
            publish(child.withAnswer(answer).copy(activity = Subagent.Activity.Idle).event(AssistantPhase))
            return answer
        } catch (cancelled: CancellationException) {
            publish((active ?: child).copy(activity = Subagent.Activity.Cancelled).event(AssistantPhase))
            throw cancelled
        } finally {
            active = null
        }
    }

    private fun Subagent.withAnswer(text: String): Subagent = copy(
        events = listOf(ExecutionResult.Activity(id, AssistantPhase, "message", "Ответ", detail = text)),
    )

    private companion object {
        const val TitleLimit = 80
    }
}
