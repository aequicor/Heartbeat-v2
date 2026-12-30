package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTool
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException

/** Owned by a single ask. The tool callback runs outside the caller's coroutine on the transport thread. */
internal class ReplySubmission<T : Any>(
    schema: String,
    val instructions: String,
    private val responseText: (T) -> String? = { null },
    private val validate: (String) -> T,
) : AbstractCoroutineContextElement(Key) {

    companion object Key : CoroutineContext.Key<ReplySubmission<*>>

    private var closed = false
    private var accepted: Pair<String, T>? = null

    val tool = SessionTool(
        "submit", "Submit the structured result for this step. Correct any reported errors before finishing.",
        schema, ::submit,
    )

    private fun submit(text: String): String? = synchronized(this) {
        if (closed) return "This turn has ended."
        accepted?.let { return if (it.first == text) null else "Already accepted. End the turn." }
        try {
            accepted = text to validate(text)
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IllegalArgumentException) {
            error.message ?: "Invalid submission."
        } catch (error: IllegalStateException) {
            error.message ?: "Invalid draft."
        }
    }

    fun close(): String? = synchronized(this) {
        closed = true
        accepted?.let { (raw, value) -> responseText(value) ?: raw }
    }

    fun result(): T? = synchronized(this) { accepted?.second }

    fun prompt(original: PromptMessage): PromptMessage =
        original.copy(contract = original.contract + "\n" + instructions)
}
