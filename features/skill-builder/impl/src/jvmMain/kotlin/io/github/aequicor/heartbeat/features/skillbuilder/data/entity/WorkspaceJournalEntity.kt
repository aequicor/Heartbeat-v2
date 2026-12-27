package io.github.aequicor.heartbeat.features.skillbuilder.data.entity

import kotlinx.serialization.Serializable

@Serializable
internal data class WorkspaceJournalEntity(
    val owner: String,
    val root: String? = null,
    val fingerprint: String? = null,
    val operation: String = "temporary",
    val transactional: Boolean = false,
    val keep: Boolean = false,
    val applicationBaseline: String? = null,
    val edits: Map<String, Edit> = mapOf(),
    val omitted: Set<String> = setOf(),
    val changes: Map<String, Change> = mapOf(),
    val directories: List<String> = listOf(),
    /** Project-local snapshot exclusions frozen with the baseline. */
    val excluded: List<String> = listOf(),
    val reviewId: String? = null,
    val reviewReady: Boolean = false,
    val reviewRestored: Boolean = false,
    val reviewOmitted: Set<String> = setOf(),
) {

    @Serializable
    data class Edit(val before: String?, val after: String?)

    @Serializable
    data class Change(val before: String?, val after: String?, val staging: String? = null)
}
