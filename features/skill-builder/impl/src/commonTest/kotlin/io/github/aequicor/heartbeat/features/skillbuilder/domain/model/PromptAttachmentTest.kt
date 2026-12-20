package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PromptAttachmentTest {

    private fun attachment(
        id: String,
        name: String,
        mimeType: String? = "image/png",
        description: String? = null,
        deferred: Boolean = false,
    ) = PromptAttachment(
        id = id,
        name = name,
        mimeType = mimeType,
        sizeBytes = 42,
        managedPath = "skill-builder/scope/$id/attachment.png",
        description = description,
        deferred = deferred,
    )

    @Test
    fun importedTaskAttachmentsTravelWithTheExecutionMessage() {
        val image = attachment("image", "reference.png", description = "Дизайн-референс")
        val input = Experiment(
            "project",
            prompt = "Задача",
            promptDetails = Experiment.Details(files = listOf(image)),
        )

        val rendered = input.render(PromptStage.Execution)

        assertEquals("Задача", rendered.text)
        assertEquals(listOf(image), rendered.attachedFiles)
        assertEquals(
            rendered.attachedFiles,
            input.render(PromptStage.Execution, PromptContext(variant = Hypothesis("H", "rewritten"))).attachedFiles,
        )
    }

    @Test
    fun referencedStagePromptRendersMetadataAndCarriesFiles() {
        val image = attachment("image", "reference.png", description = "Дизайн-референс")
        val note = attachment("note", "notes.txt", mimeType = "text/plain", deferred = true)
        val input = Experiment(
            "project",
            prompt = "Задача",
            expected = "Результат",
            promptDetails = Experiment.Details(files = listOf(image)),
            hypothesisDetails = Experiment.Details(files = listOf(note)),
            templates = PromptTemplates(
                hypotheses = "Опиши \${params.prompt_attachments}",
                criteria = "Критерии",
                execution = "",
                evaluation = "Оценка",
                hypothesesSystem = "",
        ),
        )

        val rendered = input.render(PromptStage.Hypotheses)

        assertTrue("reference.png" in rendered.body)
        assertTrue("Дизайн-референс" in rendered.body)
        assertEquals(listOf(note, image), rendered.attachedFiles)
        assertEquals(note, rendered.attachedFiles.first())
        assertTrue(rendered.attachedFiles.last().description == "Дизайн-референс")
    }

    @Test
    fun draftChatCarriesImportedFilesAndTheirMetadata() {
        val file = attachment("image", "reference.png", description = "Референс")
        val draft = Hypothesis(
            "Черновик",
            "Задача",
            fileAttachments = listOf(file),
            draft = "Сделай по референсу",
        )
        val input = Experiment("project", prompt = "Задача", hypotheses = listOf(draft))

        val prompt = input.hypothesisChatPrompt(draft, "Сделай по референсу")

        assertEquals(listOf(file), prompt.attachedFiles)
        assertTrue("reference.png" in prompt.body)
        assertTrue("Референс" in prompt.body)
    }

    @Test
    fun stageAttachmentMentionIsAddedForImportedFiles() {
        val stage = Experiment.Details(files = listOf(attachment("a", "note.txt", mimeType = "text/plain")))
        val input = Experiment("project", hypothesisDetails = stage)

        assertTrue("\${attachments}" in input.prompts.hypothesesSystem.orEmpty())
    }
}
