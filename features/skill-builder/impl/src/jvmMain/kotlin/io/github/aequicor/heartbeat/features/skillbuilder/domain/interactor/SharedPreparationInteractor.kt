package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.SharedPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.taskMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.TimeSource

internal class SharedPreparationInteractor(private val agent: AgentDataSource) {

    @Throwable(CancellationException::class)
    suspend fun prepare(input: Experiment, directory: String): Result<SharedPreparation?> = runCatching {
        if (!input.sharedPreparation) return@runCatching null
        val started = TimeSource.Monotonic.markNow()
        val reply = agent.askReaderReply(
            // Only original task attachments belong in project research.
            input, input.preparationProfile, directory, PromptStage.Execution,
            AgentDataSource.PreparationPhase,
            input.taskMessage(null, preview = false).copy(contract = SharedPreparation.Instructions),
            bound = true,
        )
        check(reply.text.isNotBlank()) { "Подготовка должна вернуть непустой контекст." }
        check(!containsSecrets(reply.text)) { "В контексте подготовки обнаружены секретные данные." }
        SharedPreparation(reply.text, started.elapsedNow().inWholeMilliseconds, reply.charge)
    }.rethrowCancellation()
}
