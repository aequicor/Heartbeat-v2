package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

/**
 * A user-supplied file attached to an experiment prompt, a stage prompt or a hypothesis discussion.
 *
 * [managedPath] is relative to the application attachments directory. The file is copied there on
 * import so the attachment keeps working after the source file is moved or deleted.
 */
@Serializable
public data class PromptAttachment(
    val id: String = Uuid.random().toString(),
    val name: String,
    val mimeType: String? = null,
    val sizeBytes: Long = 0,
    val managedPath: String,
    val description: String? = null,
    /** Send the managed file as an agent-readable link instead of embedding its content. */
    val deferred: Boolean = false,
)
