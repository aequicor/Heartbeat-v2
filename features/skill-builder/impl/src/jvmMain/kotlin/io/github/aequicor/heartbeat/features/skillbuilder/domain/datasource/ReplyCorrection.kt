package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

/** A correction can only submit another text turn through the current session. */
internal fun interface ReplyCorrection {

    @Throwable(CancellationException::class)
    suspend fun correct(first: Reply, format: Format, request: suspend (Int, String) -> Reply): Reply
}
