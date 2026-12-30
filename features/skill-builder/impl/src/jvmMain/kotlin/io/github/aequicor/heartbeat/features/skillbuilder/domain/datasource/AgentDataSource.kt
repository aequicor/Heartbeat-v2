package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.isReadMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal interface AgentDataSource {

    val engines: Map<String, String>

    val engineCatalog: Flow<Map<String, String>> get() = flowOf(engines)

    /** Read-only compatibility with an earlier version's standalone snapshot. */
    suspend fun legacyImage(experiment: String, execution: String): String?

    /** Confirms closure of every session bound to the snapshot, including a separate evaluator engine. */
    suspend fun verifyRelease(snapshot: String)

    /** Called only after explicit operator confirmation, while holding the recovery journal's exclusive lease. */
    suspend fun verifyRecovery(snapshot: String) = verifyRelease(snapshot)

    data class Settings(
        val selectors: SessionSettings,
        val supportsProjectWrite: Boolean,
    ) {

        val additional: List<SessionSettings.Option> get() = selectors.additionalOptions()

        fun resolved(requested: EngineProfile): EngineProfile {
            val mode = selectors.securityMode?.current.orEmpty()
            return requested.copy(
                model = selectors.model?.current.orEmpty(),
                effort = selectors.reasoning?.current.orEmpty(),
                // Some engines start in a privileged mode. Never adopt it as a default.
                mode = mode.takeIf { it.isReadMode() || it == requested.mode }.orEmpty(),
                options = additional.filter { it.currentConfirmed }.associate { it.id to it.current.profileValue() },
            )
        }
    }

    suspend fun discover(input: Experiment, folder: String): Settings

    enum class Delivery { NoOutstandingAnswer, Unknown, SessionClosed }

    suspend fun checkDelivery(experiment: String): Delivery

    suspend fun answer(request: AgentRequest, option: String, values: Map<String, List<String>>)

    data class Reply(
        val text: String,
        val compiled: Boolean? = null,
        val diagnostic: String? = null,
        // In-memory references only. The report determines which artifacts become evidence.
        val artifacts: Map<String, String> = mapOf(),
        val charge: ExecutionResult.Charge = ExecutionResult.Charge(),
        val illustrations: List<String> = listOf(),
        /** Commands and interactive tools observed in this assessment turn, independent of the model's report. */
        val assessmentActions: Set<String> = setOf(),
    )

    suspend fun ask(
        input: Experiment,
        directory: String,
        phase: String,
        prompt: PromptMessage,
        snapshot: String? = null,
        execution: String? = null,
        onEdited: suspend (Set<String>) -> Unit = {},
        isolatedReview: Boolean = false,
        // Execution can produce a verified patch without a final chat message.
        hasExecutionChanges: (suspend () -> Boolean)? = null,
    ): Reply

    companion object {

        const val PreparationPhase = "Подготовка эксперимента"
        const val HypothesisPhase = "Гипотезы"
        const val DraftPhase = "Обсуждение гипотезы"
        const val AssistantPhase = "Агент эксперимента"
        const val SubagentPhase = "Субагент эксперимента"
    }
}

internal fun SessionSettings.additionalOptions(): List<SessionSettings.Option> {
    val selectors = setOf(model?.id, reasoning?.id, securityMode?.id)
    return options.filterNot { it.id in selectors }
}

internal fun SessionSettings.Value.profileValue(): String = when (this) {
    is SessionSettings.Value.ChoiceId -> id
    is SessionSettings.Value.Toggle -> enabled.toString()
}
