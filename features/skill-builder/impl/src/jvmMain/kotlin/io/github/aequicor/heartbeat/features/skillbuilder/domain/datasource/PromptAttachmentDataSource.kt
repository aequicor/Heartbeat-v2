package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface PromptAttachmentDataSource {

    /** Reads at most [maxBytes] + 1 bytes so callers can detect an oversized embedded attachment. */
    @Throwable(Exception::class, CancellationException::class)
    suspend fun read(attachment: PromptAttachment, maxBytes: Int): ByteArray

    /** Returns a file URI of the managed copy that the agent can open. */
    @Throwable(Exception::class, CancellationException::class)
    suspend fun reference(attachment: PromptAttachment): String
}
