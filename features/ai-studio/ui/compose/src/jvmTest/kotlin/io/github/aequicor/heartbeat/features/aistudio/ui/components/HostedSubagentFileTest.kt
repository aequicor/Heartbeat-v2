package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import kotlin.test.Test
import kotlin.test.assertEquals

internal class HostedSubagentFileTest {
    @Test
    fun deferredLocalLinkUsesTheExistingParentResolver() {
        val file = Screen.File("id", "file.txt", "text", "", originalUri = "file:///workspace/file.txt",
            deferredReading = true)
        assertEquals(
            AiStudioAction.OpenAttachmentLink("file:///workspace/file.txt"), hostedSubagentFileAction(file, "x"),
        )
    }

    @Test
    fun storedVersionDoesNotFallBackToAPotentiallyChangedOriginal() {
        val file = Screen.File("id", "file.txt", "text", "snapshot", originalUri = "file:///workspace/file.txt")
        assertEquals(AiStudioAction.OpenFile(file.openId), hostedSubagentFileAction(file, "x"))
        assertEquals(AiStudioAction.OpenFile("x"), hostedSubagentFileAction(null, "x"))
    }
}
