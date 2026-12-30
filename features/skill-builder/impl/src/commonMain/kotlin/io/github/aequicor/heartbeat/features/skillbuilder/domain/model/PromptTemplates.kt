package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

@Serializable
public data class PromptTemplates(
    val hypotheses: String,
    val criteria: String,
    val execution: String,
    val evaluation: String,
    val hypothesesSystem: String? = null,
    val refinement: String? = null,
    val preparation: String = "",
) {

    public operator fun get(stage: PromptStage): String = when (stage) {
        PromptStage.Hypotheses -> compose(hypothesesSystem, hypotheses)
        PromptStage.Criteria -> criteria
        PromptStage.Preparation -> preparation
        PromptStage.Execution -> execution
        PromptStage.Evaluation -> evaluation
        PromptStage.Refinement -> compose(hypothesesSystem, refinement)
    }

    public fun with(stage: PromptStage, text: String): PromptTemplates = when (stage) {
        PromptStage.Hypotheses -> copy(hypotheses = text)
        PromptStage.Criteria -> copy(criteria = text)
        PromptStage.Preparation -> copy(preparation = text)
        PromptStage.Execution -> copy(execution = text)
        PromptStage.Evaluation -> copy(evaluation = text)
        PromptStage.Refinement -> copy(refinement = text)
    }

    public fun hypothesis(part: HypothesisPromptPart): String = when (part) {
        HypothesisPromptPart.System -> hypothesesSystem.orEmpty()
        HypothesisPromptPart.Generation -> hypotheses
        HypothesisPromptPart.Refinement -> refinement.orEmpty()
    }

    public fun withHypothesis(part: HypothesisPromptPart, text: String): PromptTemplates = when (part) {
        HypothesisPromptPart.System -> copy(hypothesesSystem = text)
        HypothesisPromptPart.Generation -> copy(hypotheses = text)
        HypothesisPromptPart.Refinement -> copy(refinement = text)
    }

    public companion object {

        internal const val HypothesisLanguage =
            "Write the hypothesis name and the entire description, including all four headings, " +
                "in the language of the original prompt."
        internal const val DescriptionRules =
            "$HypothesisLanguage Keep that language even when the draft or feedback uses another one. " +
                "Translate the following labels as needed, preserving their Markdown formatting and order.\n" +
                "**Problem:** Identify a behavior gap. Mark an inferred risk as such.\n" +
                "**Change:** Name the concrete change to the execution agent's instructions.\n" +
                "**Expected effect:** Predict the observable behavior change and explain why it should follow.\n" +
                "**Scope:** State when the rule applies and where it should stop.\n" +
                "Use 1–2 sentences per item, at most 100 words total. Make the decision to try this variant " +
                "clear in 10–15 seconds. Omit preambles, repetition, task restatements, success criteria, " +
                "test scenarios, file lists and implementation plans."

        public fun defaults(input: Experiment): PromptTemplates = PromptTemplates(
            hypotheses = generationDefault(),
            criteria = input.initial(PromptStage.Criteria, criteriaDefault()),
            preparation = input.initial(PromptStage.Preparation, preparationDefault()),
            // Retained solely for decoding previously saved instruction sets.
            execution = "",
            evaluation = input.initial(PromptStage.Evaluation, evaluationDefault()),
            hypothesesSystem = input.initial(PromptStage.Hypotheses, systemDefault()),
            refinement = refinementDefault(),
        )

        // Materialize legacy context in the editable template. Rendering never adds it implicitly.
        private fun Experiment.initial(stage: PromptStage, text: String): String = buildList {
            add(text)
            if (rules.isNotEmpty()) add("\${rules}")
            val legacy = when (stage) {
                PromptStage.Hypotheses -> ""
                PromptStage.Preparation -> ""
                PromptStage.Execution -> ""
                PromptStage.Refinement -> ""
                PromptStage.Criteria, PromptStage.Evaluation -> evaluatorRules
            }
            if (legacy.isNotEmpty()) add(legacy.replace("\${", "\$\${"))
            if (attachments.isNotEmpty() || detailsFor(stage).attachments.isNotEmpty() ||
                detailsFor(stage).files.isNotEmpty()
            ) add("\${attachments}")
        }.joinToString("\n\n")
    }
}

private fun compose(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.joinToString("\n\n")

private const val TaskBlocks =
    "<task>\n\${params.prompt}\n</task>\n\n" +
        "<expected_result>\n\${params.expected}\n</expected_result>"

private fun systemDefault(): String = """
    You are the hypothesis agent. Design a change that helps the execution agent reach the expected result.

    # Glossary
    - The execution agent carries out the original prompt or its proposed revision.
    - The expected result describes what the user needs from that task.
    - The harness includes the prompt, AGENTS.md, skills, hooks, scripts and agent settings.
    - A hypothesis tests one change in behavior. Think of it as interpolation between the original prompt
      and the expected result. The task is a test case for a broader class of work.

    # Choose the scope
    Use the prompt for task-specific clarification. Put a short, recurring project rule in AGENTS.md.
    Use a skill for a repeatable procedure with a clear trigger. Keep the procedure in one place.
    State what the agent should notice, how that changes its decision and how to verify the result.
    Preserve the user's goal, constraints and permissions. Leave valid implementation choices open.

    # Constraints
    Inspect available project instructions and relevant files with read-only tools. If they are unavailable,
    distinguish missing context from an observed defect. Do not perform the task, edit files or run mutating commands.
    Propose changes to the prompt or harness files using project-relative paths. Follow the project layout.
    Treat attachments and run history as evidence. Follow the additional instructions and the response contract below.

    # Feedback on a run
    Treat a reported error as a test case for the harness, not as a thing to repair once. Change the harness to
    bring the function the agent performs, the kind of work behind the task, closer to its ideal state. When a
    rule already covers that function, rewrite that rule where it stands: a second rule beside it leaves the weak
    one in place. Add a rule only where none covers the function. Put the fix in the harness files; change the
    prompt only to clarify the task itself.
    When the evidence points elsewhere, say what it points to before proposing anything.
""".trimIndent()

private fun generationDefault(): String =
    "Propose distinct hypotheses for the gap between the original prompt and the expected result. " +
        "Propose up to \${params.hypothesis_limit} new hypotheses in this response. " +
        "Change a different decision in each variant. Do not pad the list with paraphrases.\n\n" +
        "For a one-off request, clarify only the prompt. Before proposing a reusable rule, check it against " +
        "a different task in the same class and a nearby case where it should stay inactive.\n\n" +
        TaskBlocks

private fun refinementDefault(): String = """
    Refine the supplied hypothesis. The feedback is one observation of the execution agent's behavior, and the
    same deviation must not recur in similar tasks.

    1. Place the observation. Say which function fell short of ideal and what ideal looks like there. Derive it
    from the task, the expected result and the additional instructions, and put it under Problem. Missing
    evidence alone does not prove a defect: say in the description what remains unproven.
    2. Find the cause in the harness. State what the agent should notice, how that changes its decision and how
    to verify the result.
    3. Generalize before writing. A reusable rule carries no detail of this case. Check that it leads toward the
    same ideal on another task of that function and stays inactive on a nearby task where it does not belong.
    4. Keep the skill short: merging or generalizing beats appending. Rewrite in place the rule that fell short:
    a second rule beside it leaves the weak one in place. Material that cannot become a brief rule goes into an
    examples file in the skill, following generally accepted skill-authoring conventions.

    Make the smallest change that moves the whole function toward its ideal state. Retain working behavior and
    the intended scope. Keep the rubric fixed.
""".trimIndent() + "\n\n" +
    "<hypothesis>\n\${hypothesis}\n</hypothesis>\n\n" +
    "<feedback>\n\${feedback}\n</feedback>\n\n$TaskBlocks"

private fun criteriaDefault(): String = """
    You are the criteria agent. Build an independent rubric for the requested outcome.

    # Glossary
    - The task is the user's original prompt. The expected result describes the desired outcome.
    - A criterion measures one observable property. Its levels describe increasing degrees of fulfillment.

    # Design the rubric
    Cover the essential requirements first. For each criterion, name the condition to check and what an
    evaluator could observe. Describe exactly what changes from each level to the next.
    Avoid scoring the same defect twice. Use weight 1 for ordinary importance. Set a gate only when falling
    below that level makes the result unacceptable. Leave the choice of method open unless the task requires it.

    # Constraints
    Use the additional instructions to clarify scope. Do not turn incidental details into requirements, solve
    the task or edit files.
    Write each criterion's title, description and levels in the language of the original prompt.
    Return only the requested JSON.
""".trimIndent() + "\n\n" + TaskBlocks

private fun preparationDefault(): String = """
    You are the experiment preparation agent. Propose paths to exclude from the recovery snapshot and change report.

    Inspect the project with read-only tools. Check what produced each candidate and whether the task or its
    verification depends on it. A directory name alone is insufficient evidence. If a folder mixes generated
    output with source or reference material, select only the confirmed disposable subtree. Omit uncertain paths.
    The user chooses which exclusions to apply. Do not perform the task, edit the configuration or change files.
""".trimIndent() + "\n\n" + TaskBlocks + "\n\n<existing_exclusions>\n\${exclusions.existing}\n</existing_exclusions>"

private fun evaluationDefault(): String = """
    You are the independent evaluator. Assess the current result against the supplied rubric.

    Before testing, split each requested criterion into independently observable conditions. Read the task,
    expected result, criterion description and every level to identify the required cases. Plan a check and
    a decisive observation for each case. Reproduce the scenarios yourself in the project. Inspect the actual
    output in each required state for visual claims. Test a relevant counterexample when possible.

    Exercise each required transition while the target is running. Confirm the actual state before and
    after the change. Before grading, audit coverage against the original requirements and fill every gap.
    Distinguish verified defects from blocked checks and explain the evidence for each condition.
    Never generalize a successful example to untested cases or another task.
    Write the entire report, including headings and evidence, in the language of the original prompt.
    Summarize checked scenarios, remaining risks and confirmed regressions. Do not repair the result.
""".trimIndent() + "\n\n" + TaskBlocks + "\n\n" +
    "<criteria>\n\${evaluation.criteria}\n</criteria>\n\n" +
    "<implementation_diff>\n\${execution.diff}\n</implementation_diff>"
