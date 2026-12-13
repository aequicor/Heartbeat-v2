package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

public data class AgentRequest(
    val session: String,
    val id: String,
    val title: String,
    val options: Map<String, String>,
    val permission: Boolean = false,
    val fields: List<Field> = listOf(),
    val sending: Boolean = false,
    val command: String? = null,
    val workingDirectory: String? = null,
    val approvalOffered: Boolean = false,
    val allowOnce: String? = null,
    val readPath: String? = null,
    val acknowledged: Boolean = false,
) {

    public data class Field(
        val id: String,
        val title: String,
        val required: Boolean,
        val options: Map<String, String>,
        val multiple: Boolean,
        val freeText: Boolean,
    )
}
