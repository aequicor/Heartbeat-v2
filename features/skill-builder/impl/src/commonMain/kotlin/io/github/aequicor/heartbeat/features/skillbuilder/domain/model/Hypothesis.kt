package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

@Serializable
public data class Hypothesis(
    val name: String,
    val prompt: String,
    val description: String = "",
    val id: String = Uuid.random().toString(),
    val selected: Boolean = true,
    val draft: String? = null,
    val files: Map<String, String?> = mapOf(),
    val conversation: List<Exchange> = listOf(),
    val attachments: Map<String, String> = mapOf(),
    val generatedByAgent: Boolean = false,
    /** Extra rounds after the initial series. Null keeps the ordinary, fixed queue. */
    val throughRepeatLimit: Int? = null,
    /** A new through refinement advances the version. Repeated checks retain it. */
    val version: Int = 1,
    val parentVersion: Int? = null,
    val images: Map<String, String> = emptyMap(),
    val fileAttachments: List<PromptAttachment> = listOf(),
) {

    public companion object {

        public const val DefaultThroughRepeatLimit: Int = 2
        public const val MaxThroughRepeatLimit: Int = 10

        /** Same line matching for the on-screen comparison and the assessor's compact evidence. */
        public fun diff(before: String, after: String): List<Pair<Char, String>> = hypothesisDiff(before, after)
    }

    @Serializable
    public data class Exchange(
        val instruction: String,
        val response: String,
        val activity: List<ExecutionResult.Activity> = emptyList(),
    )
}
