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
) {

    @Serializable
    public data class Exchange(val instruction: String, val response: String)
}
