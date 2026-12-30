package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

/** The same format checks apply at tool submission and when correcting a text reply in this session. */
internal interface ReplyCorrection {

    fun submission(format: Format): ReplySubmission<String>?

    @Throwable(CancellationException::class)
    suspend fun correct(first: Reply, format: Format, request: suspend (Int, String) -> Reply): Reply
}
