package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentImportSource
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

internal class HostedImportObservationTest {
    @Test
    fun anOlderSourceFinishingCannotAcknowledgeTheNextAttempt() = runBlocking {
        val observation = HostedImportObservation()
        val finishFirst = CompletableDeferred<Unit>()
        val first = observation.guard(AttachmentImportSource { consume ->
            finishFirst.await()
            consume(listOf("first"))
        })
        val firstJob = launch(start = CoroutineStart.UNDISPATCHED) { first.withReferences { } }
        observation.observed()
        val second = observation.guard(AttachmentImportSource { consume -> consume(listOf("second")) })
        val secondJob = launch(start = CoroutineStart.UNDISPATCHED) { second.withReferences { } }
        finishFirst.complete(Unit)
        firstJob.join()
        assertFalse(secondJob.isCompleted, "Only observation of the second attempt may release it")
        observation.observed()
        secondJob.join()
    }
    @Test
    fun productionSourceFinishesWithoutAUiFrameAndTerminalIsAcknowledged() = runBlocking {
        val old = Screen(attachmentErrorFor = "chat", attachmentErrorMessage = "same")
        val flow = MutableStateFlow(old.copy(importingAttachmentsFor = setOf("chat")))
        val observation = HostedImportObservation(this, flow)
        val guarded = observation.guard(AttachmentImportSource { consume -> consume(listOf("file")) }, "chat")
        val job = launch(start = CoroutineStart.UNDISPATCHED) { guarded.withReferences { } }
        job.join()
        flow.value = old
        yield()
        assertTrue(observation.isTerminal(old), "Identical terminal errors must still be observable")
    }
}
