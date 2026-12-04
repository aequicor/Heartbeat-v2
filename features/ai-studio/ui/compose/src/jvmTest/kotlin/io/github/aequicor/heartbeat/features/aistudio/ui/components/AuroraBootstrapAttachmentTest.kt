package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
        )
        var screen by mutableStateOf(AiStudioScreenState(loading = false, sessionBootstrap = bootstrap))
        val draft = MutableStateFlow(Draft())
        val live = MutableStateFlow(LiveText())
        setContent {
            HbTheme {
                AuroraWorkspace(
                    screen, draft, live, backdrop = null, touch = false, showNavigation = false,
                    onAction = { action ->
                        if (action is AiStudioAction.SubmitSessionBootstrap) {
                            screen = screen.copy(
                                sessionBootstrap = bootstrap.copy(operation = SessionBootstrapState.Operation.CreatingSession),
                            )
                        }
                    },
                )
            }
        }

        val chip = onNodeWithContentDescription("Редактировать ${image.name}")
        val remove = onNodeWithContentDescription("Убрать ${image.name}")
        val composer = onNodeWithContentDescription("Сообщение")
        chip.assertIsEnabled().assertThumbnailVisible()
        val bounds = chip.fetchSemanticsNode().boundsInRoot
        mainClock.autoAdvance = false
        composer.performSemanticsAction(SemanticsActions.RequestFocus).performKeyInput { pressKey(Key.Enter) }
        repeat(6) {
            mainClock.advanceTimeByFrame()
            chip.assertIsNotEnabled().assertThumbnailVisible()
            remove.assertIsNotEnabled()
            assertEquals(bounds, chip.fetchSemanticsNode().boundsInRoot)
        }

        runOnIdle { screen = screen.copy(sessionBootstrap = bootstrap.copy(error = SessionBootstrapState.Error.StorageFailure)) }
        mainClock.advanceTimeByFrame()
        chip.assertIsEnabled().assertThumbnailVisible()
        remove.assertIsEnabled()

        composer.performKeyInput { pressKey(Key.Enter) }
        mainClock.advanceTimeByFrame()
        chip.assertIsNotEnabled().assertThumbnailVisible()
        runOnIdle {
            val chat = Chat("fixture-chat", "Created session", "")
            draft.value = Draft(chat.id)
            screen = screen.copy(
                chat = chat, sessionBootstrap = null, submittingDrafts = setOf(chat.id),
                messages = listOf(User("fixture-message", "11:00", "", listOf(image), delivery = Delivery.Sending)),
            )
        }
        mainClock.advanceTimeByFrame()
        chip.assertDoesNotExist()
        onNodeWithContentDescription("Открыть ${image.name}").assertThumbnailVisible()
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
