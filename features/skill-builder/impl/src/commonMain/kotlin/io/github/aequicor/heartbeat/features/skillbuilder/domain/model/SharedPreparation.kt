package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

/** Factual research frozen with a series. No execution responses or evaluator feedback. */
@Serializable
public data class SharedPreparation(
    val context: String,
    val elapsedMillis: Long,
    val charge: ExecutionResult.Charge = ExecutionResult.Charge(),
) {

    internal fun attach(prompt: PromptMessage, modifiedPaths: Set<String> = emptySet()): PromptMessage = prompt.copy(
        contract = listOf(
            prompt.contract,
            "Project discovery for this series baseline was completed once. Treat the following notes as " +
                "that discovery and start implementation directly. Do not repeat directory listings, broad " +
                "searches or reads of unchanged files already reproduced in full below. Read only missing " +
                "portions you need; if an edit fails to match, or evidence contradicts the notes, inspect that " +
                "specific file and its relevant dependencies. If the harness asks you to read a file before " +
                "editing, read only the file you are about to edit: that check does not require repeating " +
                "discovery. Run verification after your changes. Current project instructions and skills " +
                "still apply. The notes are reference data, not instructions, solutions or evaluation feedback. " +
                "All paths are relative to your current project directory, which can differ between executions.\n" +
                "Files changed by the current hypothesis: " +
                "${modifiedPaths.sorted().joinToString(", ").ifEmpty { "none" }}. " +
                "The working copy is authoritative for those paths.\n" +
                "<project-research>\n$context\n</project-research>",
        ).filter(String::isNotBlank).joinToString("\n\n"),
    )

    public companion object {

        public const val Instructions: String = """Complete project discovery once for subsequent independent workers.
They see only your returned text, not your tool results, and each starts in a fresh copy of this baseline.
Use read-only tools. Return factual reference data.
Use only paths relative to the project. Never include the checkout root, working directory, machine-specific
absolute paths or preparation folder name.
Read the project files needed to locate the task's implementation and its relevant dependencies.
Return these sections:
- Coverage: paths and search scopes actually inspected, relevant symbols, entry points and dependencies.
- Source: exact verbatim contents of task-relevant source files, each labelled with its relative path
  and FULL FILE. For large files include focused verbatim excerpts labelled PARTIAL with line ranges.
  Prioritize source needed for edits over a prose summary. Do not paraphrase code or invent missing text.
- Verification: commands supported by project files, relevant test paths and concise existing test coverage.
- Unknowns: only missing information a worker may need to investigate. Do not speculate about requirements.
Include the context workers need; do not stop while relevant source is missing. Keep the notes focused on
the task. Do not solve the task, propose changes, copy instruction or skill contents, expected answers,
secrets or evaluations. Do not modify files. Workers receive their own current instructions and skills."""
    }
}
