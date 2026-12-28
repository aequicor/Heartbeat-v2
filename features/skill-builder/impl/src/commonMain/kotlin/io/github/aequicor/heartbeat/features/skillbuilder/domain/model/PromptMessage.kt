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
    /** Chosen by the caller, never inferred from a translated phase label or the agent's text. */
    val format: Format = Format.Text,
) {

    public enum class Format {
        Text, Exclusions, Hypotheses, Discussion, Criteria, Assessment, Regressions, Command, Edits, Files,
    }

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

internal fun PromptStage.replyFormat(ids: List<Int>?): PromptMessage.Format = when (this) {
    PromptStage.Preparation -> PromptMessage.Format.Exclusions
    PromptStage.Hypotheses, PromptStage.Refinement -> PromptMessage.Format.Hypotheses
    PromptStage.Criteria -> PromptMessage.Format.Criteria
    PromptStage.Evaluation -> if (ids != null && ids.isEmpty()) PromptMessage.Format.Regressions
        else PromptMessage.Format.Assessment
    PromptStage.Execution -> PromptMessage.Format.Text
}
