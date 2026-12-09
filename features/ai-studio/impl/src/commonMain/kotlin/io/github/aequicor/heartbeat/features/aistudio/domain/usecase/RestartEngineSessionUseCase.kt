package io.github.aequicor.heartbeat.features.aistudio.domain.usecase

import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineConversationDataSource
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal fun interface RestartEngineSessionUseCase {

    @Throwable(Exception::class, CancellationException::class)
    suspend operator fun invoke(
        sessionId: String,
        stale: ChatEngineConversationDataSource,
    ): Result<ChatEngineConversationDataSource>
}
