package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent.PromptFile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forRole
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TaskFilesTest {

    private val input = Experiment(
        project = "example", prompt = "  Дословный текст\n",
        promptDetails = Experiment.Details(mapOf("пример 1.txt" to "input", "doc" to "deferred"), setOf("doc")),
        executorDetails = Experiment.Details(mapOf("old" to "override")),
        expectedDetails = Experiment.Details(mapOf("secret" to "expected result")),
    )

    @Test
    fun originalTextIsTheOnlyPromptAndFileTransportRespectsAgentCapabilities() {
        val prompt = input.render(PromptStage.Execution)
        val executor = input.forRole(false)
        val path = Path.of(".").toRealPath().toString()
        val files = prompt.taskFiles(executor, path, embedded = true)
        assertEquals(input.prompt, prompt.text)
        assertEquals(2, files.size)
        val resource = assertIs<PromptFile.Resource>(files.first())
        assertEquals(PromptFile.Resource.Content.Text("input"), resource.content)
        assertEquals("пример 1.txt", resource.name)
        val link = assertIs<PromptFile.ResourceLink>(files.last())
        assertTrue(link.uri.endsWith(prompt.files.values.single()))
        assertEquals("doc", link.name)
        val fallback = prompt.taskFiles(executor, path, embedded = false)
        assertEquals(PromptFile.Text("пример 1.txt\ninput"), fallback.first())
        assertEquals(link, fallback.last())
    }

    @Test
    fun separatelySentAttachmentsStillRequireSecretChecks() {
        val details = Experiment.Details(mapOf("config" to "api_key=abcdefghijklmnop"))
        val source = input.copy(promptDetails = details)
        assertFailsWith<IllegalArgumentException> {
            source.render(PromptStage.Execution).taskFiles(source.forRole(false), ".", embedded = true)
        }
    }

    @Test
    fun assessorOnlyReceivesFramesWhenImagesAreAdvertised() {
        val worker = input.render(PromptStage.Execution)
        val review = worker.copy(frames = listOf("png"))
        assertTrue(worker.assessmentImages(true).isEmpty())
        assertEquals(listOf(PromptFile.Image("image/png", "png")), review.assessmentImages(true))
        assertTrue(review.assessmentImages(false).isEmpty())
    }
}
