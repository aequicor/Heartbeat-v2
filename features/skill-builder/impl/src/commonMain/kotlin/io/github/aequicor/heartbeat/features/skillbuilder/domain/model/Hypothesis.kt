package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

internal fun sensitiveName(name: String): Boolean = name.lowercase().let {
    it == ".env" || it.startsWith(".env.") || it in setOf(
        ".ssh", ".aws", ".azure", ".codex", ".npmrc", ".pypirc", ".netrc", ".git-credentials",
        "credentials", "credentials.json", "id_rsa", "id_ed25519", "id_ecdsa",
    ) ||
        it.endsWith(".pem") || it.endsWith(".key") || it.endsWith(".p12") || it.endsWith(".keystore")
}

private val DeviceName = Regex("con|prn|aux|nul|com[1-9]|lpt[1-9]", RegexOption.IGNORE_CASE)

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
    val images: Map<String, String> = mapOf(),
    val fileAttachments: List<PromptAttachment> = listOf(),
    /** The previous execution can differ from the candidate chosen as the parent. */
    internal val refinedAfter: Int? = null,
) {

    /** Only the executor's prompt and project files affect a repeat. */
    public fun changesExecution(previous: Hypothesis): Boolean =
        id == previous.id && (prompt != previous.prompt || files != previous.files)

    public fun versionsIn(input: Experiment): List<Hypothesis> =
        (input.versionHistory[id].orEmpty() + this).sortedByDescending { it.version }

    public fun asDraftIn(input: Experiment): Hypothesis {
        val card = input.hypotheses.singleOrNull { it.id == id } ?: return this
        val draft = input.drafts[id]
        return if (draft != null && card.versionsIn(input).none { it.version == draft.version }) {
            copy(version = draft.version, parentVersion = draft.parentVersion)
        } else {
            val number = input.nextVersion(id)
            val source = (draft ?: this).version.takeIf { it < number } ?: parentVersion ?: card.version
            copy(version = number, parentVersion = source, refinedAfter = null)
        }
    }

    public companion object {

        public const val DefaultThroughRepeatLimit: Int = 2
        public const val MaxThroughRepeatLimit: Int = 10

        /** Store one portable, project-relative spelling for proposals, drafts and recovery. */
        public fun filePath(raw: String): String? {
            val path = raw.replace('\\', '/').removePrefix("./")
            return path.takeIf {
                it.split('/').all { part ->
                    part.isNotBlank() && !part.endsWith('.') && !part.endsWith(' ') &&
                        part.none { char -> char.isISOControl() || char in ":*?\"<>|" } &&
                        !DeviceName.matches(part.substringBefore('.').trimEnd()) &&
                        !part.equals(".git", true) && !part.equals(".heartbeat", true) &&
                        !part.startsWith(".heartbeat-", true) && !sensitiveName(part)
                }
            }
        }

        /** Same line matching for the on-screen comparison and the assessor's compact evidence. */
        public fun diff(before: String, after: String): List<Pair<Char, String>> = hypothesisDiff(before, after)
    }

    @Serializable
    public data class Exchange(
        val instruction: String,
        val response: String,
        val activity: List<ExecutionResult.Activity> = listOf(),
    )
}
