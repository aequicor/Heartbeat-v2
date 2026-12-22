package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Each child owns its client and callbacks. Only the enclosing turn controls their lifetime. */
internal class AssistantDelegation(
    private val publish: (ExecutionResult.Activity) -> Unit,
    private val requests: (List<AgentRequest>) -> Unit,
    private val create: ((List<AgentRequest>) -> Unit, (ExecutionResult.Activity) -> Unit) -> AgentDataSource,
) {

    private val waiting = mutableMapOf<AgentDataSource, List<AgentRequest>>()
    private val slots = Semaphore(Parallelism)

    fun owner(request: AgentRequest): AgentDataSource? = synchronized(waiting) {
        waiting.entries.firstOrNull { request in it.value }?.key
    }

    private fun pending(client: AgentDataSource, entries: List<AgentRequest>) = synchronized(waiting) {
        if (entries.any { it.acknowledged }) requests(entries)
        val open = entries.filterNot { it.acknowledged }
        if (open.isEmpty()) waiting.remove(client) else waiting[client] = open
        requests(waiting.values.flatten())
    }

    suspend fun run(
        tasks: List<String>,
        analyze: suspend (String, AgentDataSource) -> String,
    ): List<Map<String, String>> = coroutineScope {
        tasks.map { task ->
            async {
                slots.withPermit { Worker(task.redactSecrets()).execute(analyze) }
            }
        }.awaitAll()
    }

    private inner class Worker(private val task: String) {

        private var child = Subagent(
            id = Uuid.random().toString(),
            title = task.lineSequence().first().take(TitleLimit),
            description = task,
            activity = Activity.Running,
        )
        private val client = lazy { create(::receive, ::capture) }

        private fun receive(entries: List<AgentRequest>) {
            pending(client.value, entries)
            report(if (entries.any { !it.acknowledged }) Activity.RequiresAction else Activity.Running)
        }

        private fun capture(event: ExecutionResult.Activity) {
            if (event.kind == "message" && event.title.isNotBlank()) report(text = event.title.redactSecrets())
        }

        @Synchronized
        private fun report(state: Activity? = null, text: String? = null) {
            val events = if (text == null) child.events else listOf(
                ExecutionResult.Activity(child.id, AssistantPhase, "message", "Ответ", detail = text),
            )
            child = child.copy(activity = state ?: child.activity, events = events)
            publish(child.event(AssistantPhase))
        }

        suspend fun execute(analyze: suspend (String, AgentDataSource) -> String): Map<String, String> {
            report()
            try {
                val result = runCatching { analyze(task, client.value).redactSecrets() }.rethrowCancellation()
                currentCoroutineContext().ensureActive()
                val error = result.exceptionOrNull()
                if (error != null) {
                    if (error !is Exception) throw error
                    val reason = error.message?.redactSecrets() ?: "Нет ответа субагента"
                    report(Activity.Failed, reason)
                    return mapOf("task" to task, "error" to reason)
                }
                val answer = result.getOrThrow()
                report(Activity.Idle, answer)
                return mapOf("task" to task, "answer" to answer)
            } catch (cancelled: CancellationException) {
                report(Activity.Cancelled)
                throw cancelled
            } finally {
                if (client.isInitialized()) pending(client.value, listOf())
            }
        }
    }

    private companion object {
        const val Parallelism = 4
        const val TitleLimit = 80
    }
}
