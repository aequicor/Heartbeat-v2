package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SharedPreparationTest {

    @Test
    fun attachesResearchAsReferenceAfterTheTaskContract() {
        val prompt = PromptMessage("Fix the scheduler.", "Return the changed files.")
        val attached = SharedPreparation("## Source\npolicy.py", 10).attach(prompt)

        assertEquals("Fix the scheduler.", attached.body)
        assertTrue(attached.contract.startsWith("Return the changed files.\n\n"))
        assertContains(attached.contract, "Project discovery for this series baseline was completed once.")
        assertContains(attached.contract, "Do not repeat directory listings")
        assertContains(attached.contract, "read only the file you are about to edit")
        assertContains(attached.contract, "<project-research>\n## Source\npolicy.py\n</project-research>")
    }

    @Test
    fun namesFilesChangedByTheCurrentHypothesis() {
        val prompt = PromptMessage("Fix the scheduler.", "")
        val attached = SharedPreparation("notes", 0).attach(prompt, setOf("src/b.py", "src/a.py"))

        assertContains(attached.contract, "Files changed by the current hypothesis: src/a.py, src/b.py.")
        assertContains(attached.contract, "The working copy is authoritative for those paths.")
        assertFalse(attached.contract.contains("must not be reused"))
    }

    @Test
    fun instructionsRequestVerbatimRelativeSource() {
        assertContains(SharedPreparation.Instructions, "exact verbatim contents")
        assertContains(SharedPreparation.Instructions, "Never include the checkout root")
        assertContains(SharedPreparation.Instructions, "returned text, not your tool results")
        assertFalse(SharedPreparation.Instructions.contains("12000"))
    }

    @Test
    fun researchIsNotCappedOrTruncated() {
        val context = "note ".repeat(5_000)
        val attached = SharedPreparation(context, 0).attach(PromptMessage("task", ""))

        assertContains(attached.contract, "<project-research>\n$context\n</project-research>")
        assertFalse(attached.contract.contains("at most 12000"))
    }

    @Test
    fun reminderFollowsTheNotesAndOpensTheResearch() {
        val attached = SharedPreparation("## Source\npolicy.py", 0).attach(PromptMessage("task", ""))
        val notes = attached.contract.indexOf("<project-research>")
        val end = attached.contract.indexOf("</project-research>")

        assertTrue(attached.contract.indexOf("Project discovery for this series baseline was completed once.") < notes)
        assertTrue(attached.contract.indexOf("End of the research notes.") > end)
        assertContains(attached.contract, "repository history or branch exploration")
        assertContains(attached.contract, "search inside the directories the notes cover")
        assertContains(attached.contract, "do not list those directories again")
    }

    @Test
    fun toolGuidanceAloneIsGivenToAnAgentThatReviewsTheProject() {
        val prompt = PromptMessage("Review the result.", "Return the levels.")

        val advised = SharedPreparation("notes", 0, tooling = "Search inside src.").advise(prompt)

        assertEquals(
            "Return the levels.\n\nTool guidance for this repository, checked during that research. " +
                "Follow it: Search inside src.",
            advised.contract,
        )
        assertEquals("Review the result.", advised.body)
        assertEquals(prompt, SharedPreparation("notes", 0).advise(prompt))
    }

    @Test
    fun instructionsRequestRepositoryContextAndAFileIndex() {
        assertContains(SharedPreparation.Instructions, "- Repository:")
        assertContains(SharedPreparation.Instructions, "Start with an index")
        assertContains(SharedPreparation.Instructions, "Never modify files or Git state")
        assertContains(SharedPreparation.Instructions, "relevant symbols with the files that declare and use")
        assertContains(SharedPreparation.Instructions, "- Files: the tree of the inspected directories")
    }

    @Test
    fun toolGuidanceIsGivenBeforeTheNotesAndRecalledAfterThem() {
        val attached = SharedPreparation("## Source\npolicy.py", 0, tooling = " Search inside src/app. ")
            .attach(PromptMessage("task", ""))

        val guidance = attached.contract.indexOf("Tool guidance for this repository")
        val notes = attached.contract.indexOf("<project-research>")
        assertTrue(guidance in 0 until notes)
        assertContains(attached.contract, "Follow it: Search inside src/app.")
        assertTrue(attached.contract.trimEnd().endsWith("Follow the tool guidance given before these notes."))
    }

    @Test
    fun withoutToolGuidanceNothingIsInvented() {
        val attached = SharedPreparation("notes", 0).attach(PromptMessage("task", ""))

        assertFalse(attached.contract.contains("Tool guidance"))
        assertFalse(attached.contract.contains("tool guidance"))
        val reminder = "a search over the whole project is slow on a large repository."
        assertTrue(attached.contract.trimEnd().endsWith(reminder))
    }

    @Test
    fun toolGuidanceIsTakenFromACompleteMarkedBlockOnly() {
        assertEquals(
            "Search inside features/fintech.",
            SharedPreparation.toolingOf("## Source\n<tooling>\nSearch inside features/fintech.\n</tooling>"),
        )
        assertEquals("", SharedPreparation.toolingOf("## Source\nno markers here"))
        assertEquals("", SharedPreparation.toolingOf("<tooling>\nnever closed"))
        assertEquals("", SharedPreparation.toolingOf("</tooling>\n<tooling>\ninverted"))
        assertContains(SharedPreparation.Instructions, "<tooling> before it")
        assertContains(SharedPreparation.Instructions, "search over the whole project finishes within the tool timeout")
        // The worker edits files: the research agent's own read-only limit must not leak into its guidance.
        assertContains(SharedPreparation.Instructions, "never about editing, which is the worker's task")
        // A worker's first step is looking for project instructions: a whole-project glob for them times out.
        assertContains(SharedPreparation.Instructions, "instruction files (such as AGENTS.md)")
        assertContains(SharedPreparation.Instructions, "opens them by path instead of searching for them")
        // A scoped search with a slow command still costs minutes: the fastest one must be named.
        assertContains(SharedPreparation.Instructions, "which shell search is fastest here")
        assertContains(SharedPreparation.Instructions, "naming the one that finished first")
    }

    @Test
    fun researchPromptCarriesTheOriginalTaskAndTheInstructions() {
        val input = Experiment("project", prompt = "Fix the scheduler.", expected = "It works.")

        val prompt = input.researchPrompt()

        assertEquals("Fix the scheduler.", prompt.body)
        assertEquals(SharedPreparation.Instructions, prompt.contract)
    }

    @Test
    fun checkoutRootIsRemovedFromResearch() {
        val context = "Read C:\\Work\\Project Repo\\src\\a.kt and c:/work/project repo/src/b.kt, " +
            "see file:///C:/Work/Project%20Repo/src/c.kt. The checkout is C:\\Work\\Project Repo."

        val relative = SharedPreparation.withoutCheckoutRoot(context, """C:\Work\Project Repo""")

        assertContains(relative, "Read src\\a.kt and src/b.kt, see src/c.kt.")
        assertFalse(relative.contains("C:", ignoreCase = true))
        assertEquals("## Source\npanel.kt", SharedPreparation.withoutCheckoutRoot("## Source\npanel.kt", ""))
    }

    @Test
    fun durationLabelIsCompact() {
        assertEquals("45 с", SharedPreparation("notes", 45_400).durationLabel)
        assertEquals("4 мин 51 с", SharedPreparation("notes", 291_607).durationLabel)
        assertEquals("1 ч 3 мин", SharedPreparation("notes", 3_780_000).durationLabel)
    }
}
