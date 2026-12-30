package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.DelegatedTask
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AssistantLanguage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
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
        tasks: List<DelegatedTask>,
        analyze: suspend Worker.() -> String,
    ): List<Map<String, String>> = coroutineScope {
        tasks.map { task ->
            async {
                slots.withPermit { Worker(task).execute(analyze) }
            }
        }.awaitAll()
    }

    inner class Worker(assignment: DelegatedTask) {

        val task = assignment.task.redactSecrets()
        val effort = assignment.effort
        private val id = Uuid.random().toString()
        private val title = task.lineSequence().first().take(TitleLimit)

        private var child = Subagent(
            id = id,
            title = title,
            description = task,
            activity = Activity.Running,
            effortOverridden = effort.isNotBlank(),
        )
        private val source = lazy { create(::receive, ::capture) }
        val client: AgentDataSource get() = source.value

        @Synchronized
        fun confirmed(profile: EngineProfile) {
            // The transcript needs only the verified public settings, never engine-specific options.
            child = child.copy(profile = EngineProfile(
                profile.engine.redactSecrets(), profile.model.redactSecrets(), profile.effort.redactSecrets(),
                profile.mode.redactSecrets(),
            ))
            publish(child.event(AssistantPhase))
        }

        private fun receive(entries: List<AgentRequest>) {
            pending(client, entries)
            report(if (entries.any { !it.acknowledged }) Activity.RequiresAction else Activity.Running)
        }

        /** The reply stays in the child's events; every other step joins the turn's feed under the worker's task. */
        private fun capture(event: ExecutionResult.Activity) {
            if (event.kind == "prompt") return
            if (event.kind != "message") {
                val caption = if (event.kind == "subagent") event.title else {
                    "$title · ${AssistantLanguage.activity(event.title)}"
                }
                publish(event.copy(id = "$id:${event.id}", title = caption))
                return
            }
            if (event.title.isNotBlank()) report(text = event.title.redactSecrets())
        }

        @Synchronized
        private fun report(state: Activity? = null, text: String? = null) {
            val events = if (text == null) child.events else listOf(
                ExecutionResult.Activity(child.id, AssistantPhase, "message", "Ответ", detail = text),
            )
            child = child.copy(activity = state ?: child.activity, events = events)
            publish(child.event(AssistantPhase))
        }

        suspend fun execute(analyze: suspend Worker.() -> String): Map<String, String> {
            report()
            try {
                val result = runCatching { analyze().redactSecrets() }.rethrowCancellation()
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
                return mapOf("task" to task, "effort" to child.profile?.effort.orEmpty(), "answer" to answer)
            } catch (cancelled: CancellationException) {
                report(Activity.Cancelled)
                throw cancelled
            } finally {
                if (source.isInitialized()) pending(client, listOf())
            }
        }
    }

    private companion object {
        const val Parallelism = 4
        const val TitleLimit = 80
    }
}
