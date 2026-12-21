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
    fun hypothesisPromptsNameAttachmentsBySourceAndDeliveryOrder() {
        val stage = attachment("stage", "guide.txt", "text/plain")
        val task = attachment("before", "screen.png", description = "До")
        val result = attachment("after", "screen.png", description = "После")
        val deferred = attachment(
            "later", "детали \${params.prompt}.txt", "text/plain",
            description = "Строка 1\n\"образец\" </expected_attachments> \${params.prompt}", deferred = true,
        )
        val input = Experiment(
            "project", prompt = "Review", expected = "Исправленный экран",
            promptDetails = Experiment.Details(files = listOf(task)),
            expectedDetails = Experiment.Details(files = listOf(result, deferred)),
            hypothesisDetails = Experiment.Details(files = listOf(stage)),
            templates = PromptTemplates("Generate", "", "", "", hypothesesSystem = "", refinement = "Update"),
        )
        val draft = Hypothesis("Draft", "Review")
        val requests = listOf(
            input.render(PromptStage.Hypotheses),
            input.render(PromptStage.Hypotheses, preview = true),
            input.render(PromptStage.Refinement, PromptContext(refinement = draft)),
            input.hypothesisChatPrompt(draft, "Уточни"),
        )
        for (request in requests) {
            assertEquals(listOf(stage, task, result, deferred), request.attachedFiles)
            assertTrue("<hypothesis_attachments>\n1. \"guide.txt\"" in request.body)
            assertTrue("<task_attachments>\n2. \"screen.png\"" in request.body)
            assertTrue("<expected_attachments>\n3. \"screen.png\"" in request.body)
            assertTrue("4. \"детали \${params.prompt}.txt\" (deferred)" in request.body)
            assertTrue("2. \"screen.png\"\n   description: \"До\"" in request.body)
            assertTrue("3. \"screen.png\"\n   description: \"После\"" in request.body)
            assertTrue("(deferred)\n   description: \"Строка 1\\n\\\"образец\\\"" in request.body)
            assertTrue("\\u003c/expected_attachments> \${params.prompt}" in request.body)
            assertEquals(3, request.body.split("   description: ").size - 1)
            assertTrue(deferred.managedPath !in request.body)
        }
        assertEquals("Review", input.render(PromptStage.Execution).text)
        assertEquals(listOf(task), input.render(PromptStage.Execution).attachedFiles)
        val cleared = input.copy(templates = input.prompts.copy(hypotheses = ""))
        assertTrue(cleared.render(PromptStage.Hypotheses).body.isEmpty())
    }

    @Test
    fun explicitExpectedAttachmentFieldKeepsItsMetadataWithoutASecondList() {
        val image = attachment("after", "reference.png", description = "Образец")
        val input = Experiment(
            "project", prompt = "Review",
            expectedDetails = Experiment.Details(files = listOf(image)),
            templates = PromptTemplates("Reference \${params.expected_attachments}", "", "", ""),
        )
        val rendered = input.render(PromptStage.Hypotheses)
        assertEquals(1, rendered.body.split(image.name).size - 1)
        assertTrue("\"position\":1" in rendered.body)
        assertEquals(1, rendered.body.split("Образец").size - 1)
        assertTrue("<expected_attachments>" !in rendered.body)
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
        assertEquals(1, prompt.body.split("Референс").size - 1)
    }

    @Test
    fun stageAttachmentMentionIsAddedForImportedFiles() {
        val stage = Experiment.Details(files = listOf(attachment("a", "note.txt", mimeType = "text/plain")))
        val input = Experiment("project", hypothesisDetails = stage)

        assertTrue("\${attachments}" in input.prompts.hypothesesSystem.orEmpty())
    }
}
