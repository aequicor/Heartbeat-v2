package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DiagramEditorOutline.Edit
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class MermaidDiagramOutlineTest {

    @Test
    fun inlineFlowNodesAndTheLinkCanBeEditedIndependently() = runTest {
        val initial = "flowchart LR\r\n    A(Ready) -->|go| B[Done];\r\n    %% Keep this comment\r\n"
        val outline = assertNotNull(DiagramEditorOutline.readMermaid(initial))
        assertEquals(listOf("Ready", "Done"), outline.elements.map { it.label })
        assertEquals("go", outline.relations.single().label)
        val renamed = outline.apply(Edit.Rename(outline.elements[1], "Check \"result\"")).getOrThrow()
        assertEquals(initial.replace("B[Done]", "B[\"Check #quot;result#quot;\"]"), renamed)

        val updated = assertNotNull(DiagramEditorOutline.readMermaid(renamed))
        val changed = updated.apply(Edit.ChangeRelation(updated.relations.single(), "A", "B", "next | retry", true, null))
            .getOrThrow()
        assertTrue("A(Ready) -.->|\"next #124; retry\"| B[\"Check #quot;result#quot;\"]" in changed)
        val linked = assertNotNull(DiagramEditorOutline.readMermaid(changed))
        assertEquals("next | retry", linked.relations.single().label)
        assertTrue(linked.apply(Edit.Remove(linked.elements.first())).isFailure)

        val disconnected = linked.apply(Edit.Remove(linked.relations.single())).getOrThrow()
        val result = assertNotNull(DiagramEditorOutline.readMermaid(disconnected))
        assertEquals(listOf("Ready", "Check \"result\""), result.elements.map { it.label })
        assertTrue(result.relations.isEmpty())
        assertTrue(disconnected.endsWith("    %% Keep this comment\r\n"))
    }

    @Test
    fun explicitSequenceParticipantsAndNotesKeepTheirAliases() = runTest {
        val initial = "sequenceDiagram\n    actor A as Client\n    participant B as Service\n    A->>B: Request\n"
        val outline = assertNotNull(DiagramEditorOutline.readMermaid(initial))
        val renamed = outline.apply(Edit.Rename(outline.elements.first(), "User; external")).getOrThrow()
        assertTrue("actor A as User#59; external" in renamed)
        val updated = assertNotNull(DiagramEditorOutline.readMermaid(renamed))
        assertEquals("User; external", updated.elements.first().label)
        val annotated = updated.apply(Edit.ChangeNote(null, "B", "Wait; retry")).getOrThrow()
        val withNote = assertNotNull(DiagramEditorOutline.readMermaid(annotated))
        assertEquals("Wait; retry", withNote.notes.single().label)
        assertEquals("B", withNote.notes.single().anchor)
        assertEquals("Request", withNote.relations.single().label)
    }

    @Test
    fun complexSyntaxFallsBackToSourceEditing() = runTest {
        assertNull(DiagramEditorOutline.readMermaid("flowchart LR\nA --> B --> C"))
        assertNull(DiagramEditorOutline.readMermaid("flowchart TD\nsubgraph X\nA --> B\nend"))
        assertNull(DiagramEditorOutline.readMermaid("sequenceDiagram\nA->>B: Implicit participants"))
        assertNull(DiagramEditorOutline.readMermaid("classDiagram\nclass Animal"))
    }
}
