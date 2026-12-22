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
}
