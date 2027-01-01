package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Chat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Delivery
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Draft
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ImageAttachment
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.LiveText
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.SessionBootstrapState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow

@OptIn(ExperimentalTestApi::class)
internal class AuroraBootstrapAttachmentTest {

    @Test
    fun imageRemainsVisibleUntilTheOutgoingMessageTakesOver() = runDesktopComposeUiTest(960, 680) {
        val engine = ChatEnginePickerState.Choice("fixture", "Fixture")
        val bootstrap = SessionBootstrapState(
            project = SessionBootstrapState.Project.Ungrouped,
            picker = ChatEnginePickerState(confirmed = ChatEnginePickerState.Selection(engine, null, null)),
            id = "fixture-bootstrap",
            attachments = listOf(image),
            text = "Черновик остаётся при ошибке",
        )
        var screen by mutableStateOf(AiStudioScreenState(loading = false, sessionBootstrap = bootstrap))
        val draft = MutableStateFlow(Draft())
        val live = MutableStateFlow(LiveText())
        var opened: String? = null
        val submissions = mutableListOf<AiStudioAction.SubmitSessionBootstrap>()
        setContent {
            HbTheme {
                AuroraWorkspace(
                    screen, draft, live, backdrop = null, touch = false, showNavigation = false,
                    onAction = { action ->
                        if (action is AiStudioAction.OpenFile) opened = action.id
                        if (action is AiStudioAction.SubmitSessionBootstrap) {
                            submissions += action
                            screen = screen.copy(
                                sessionBootstrap = bootstrap.copy(operation = SessionBootstrapState.Operation.CreatingSession),
                            )
                        }
                    },
                )
            }
        }

        verifyFirstSend(bootstrap.text)
        runOnIdle {
            assertEquals(1, submissions.size)
            assertEquals(bootstrap.text, submissions.single().prompt)
            screen = screen.copy(sessionBootstrap = bootstrap.copy(error = SessionBootstrapState.Error.StorageFailure))
        }
        retryAfterFailure(bootstrap.text)
        runOnIdle {
            assertEquals(2, submissions.size)
            assertTrue(submissions.all { it.prompt == bootstrap.text })
            val chat = Chat("fixture-chat", "Created session", "")
            draft.value = Draft(chat.id)
            screen = screen.copy(
                chat = chat, sessionBootstrap = null, submittingDrafts = setOf(chat.id),
                messages = listOf(User("fixture-message", "11:00", "", listOf(image), delivery = Delivery.Sending)),
            )
        }
        verifyOutgoing()
        runOnIdle { assertEquals(image.openId, opened) }
    }

    private fun ComposeUiTest.verifyFirstSend(text: String) {
        val chip = onNodeWithTag("draft-file-${image.id}")
        val remove = onNodeWithTag("remove-draft-file-${image.id}")
        val composer = onNodeWithTag("chat-input")
        val send = onNodeWithTag("chat-send")
        chip.assertIsEnabled().assertThumbnailVisible()
        composer.assertTextContains(text)
        val bounds = chip.fetchSemanticsNode().boundsInRoot
        mainClock.autoAdvance = false
        composer.performSemanticsAction(SemanticsActions.RequestFocus).performKeyInput { pressKey(Key.Enter) }
        repeat(6) {
            mainClock.advanceTimeByFrame()
            chip.assertIsNotEnabled().assertThumbnailVisible()
            remove.assertIsNotEnabled()
            send.assertIsNotEnabled()
            composer.assertIsNotEnabled().assertTextContains(text)
            assertEquals(bounds, chip.fetchSemanticsNode().boundsInRoot)
        }
    }

    private fun ComposeUiTest.retryAfterFailure(text: String) {
        val chip = onNodeWithTag("draft-file-${image.id}")
        val remove = onNodeWithTag("remove-draft-file-${image.id}")
        val composer = onNodeWithTag("chat-input")
        mainClock.advanceTimeByFrame()
        chip.assertIsEnabled().assertThumbnailVisible()
        remove.assertIsEnabled()
        composer.assertIsEnabled().assertTextContains(text)

        composer.performKeyInput { pressKey(Key.Enter) }
        mainClock.advanceTimeByFrame()
        chip.assertIsNotEnabled().assertThumbnailVisible()
    }

    private fun ComposeUiTest.verifyOutgoing() {
        val chip = onNodeWithTag("draft-file-${image.id}")
        val outgoing = onNodeWithTag("open-file-${image.id}")
        repeat(6) {
            mainClock.advanceTimeByFrame()
            chip.assertDoesNotExist()
            outgoing.assert(hasClickAction()).assertThumbnailVisible()
        }
        outgoing.performClick()
    }

    private fun SemanticsNodeInteraction.assertThumbnailVisible() {
        val pixels = assertIsDisplayed().captureToImage().toPixelMap()
        assertTrue(
            (0 until pixels.height).any { y ->
                (0 until pixels.width).any { x ->
                    val pixel = pixels[x, y]
                    pixel.red > 0.8f && pixel.green < 0.2f && pixel.blue < 0.2f
                }
            },
            "The red corner of the fixture thumbnail is visible",
        )
    }

    private companion object {
        const val PNG = "iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAEklEQVR4nGP4z8DAAMIM/4EAAB/uBfsL2WiLAAAAAElFTkSuQmCC"
        val image = File(
            "fixture-image", "fixture.png", "PNG", PNG,
            image = ImageAttachment("image/png", PNG), mimeType = "image/png", base64Encoded = true,
        )
    }
}
