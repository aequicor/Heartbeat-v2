package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlin.test.Test
import kotlin.test.assertTrue

class WizardInstructionsTest {

    @Test
    fun contractFixesTheHarnessWhenTheUserReportsAnError() {
        val contract = WizardInstructions.contract

        assertTrue("When the user reports an error in a run, fix the harness, not that one case" in contract)
        assertTrue("Name the function that fell short of ideal" in contract)
        assertTrue("moves that function toward" in contract)
        assertTrue("rewrite it where it stands instead of adding a" in contract)
        assertTrue("second one; add a rule only where none covers the function" in contract)
        assertTrue("put the fix in the skill files" in contract)
        assertTrue("Edit a hypothesis prompt only when the task statement itself is wrong" in contract)
        assertTrue("say that plainly and propose what to change instead" in contract)
        assertTrue("Never rate the result" in contract)
    }
}
