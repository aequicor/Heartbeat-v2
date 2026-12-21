package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/** File keys identify the attachment field and name. Only the generated filename reaches the file system. */
public data class PromptMessage(
    val body: String,
    val contract: String,
    val files: Map<String, String> = mapOf(),
    val substitutions: List<Substitution> = listOf(),
    /** Original task attachments travel separately from the unmodified user text. */
    val taskAttachments: Map<String, String> = mapOf(),
    /** Verified frames for the evaluator or user-supplied images for a draft conversation. */
    val frames: List<String> = listOf(),
    /** Imported file attachments that the agent receives as embedded resources or resource links. */
    val attachedFiles: List<PromptAttachment> = listOf(),
    /** The hypothesis agent already sees descriptions next to the names in the prompt. */
    val attachmentDescriptionsInBody: Boolean = false,
) {

    public enum class Kind { Value, Pending, Unknown, Empty }

    /** UTF-16 offsets in body, excluding the technical contract. The end offset is exclusive. */
    public data class Substitution(val name: String, val start: Int, val end: Int, val kind: Kind)

    public val text: String
        get() = when {
            contract.isEmpty() -> body
            body.isEmpty() -> contract
            else -> "$body\n\n$contract"
        }
}
