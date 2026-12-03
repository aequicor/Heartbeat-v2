package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.IntSize
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class HtmlMarkupUiTest {

    @Test
    fun lowerElementCommentIsIncludedWhenTheDisketteSavesTheMarkedPage() = runDesktopComposeUiTest(960, 640) {
        val saved = AtomicReference<AiStudioAction.SaveHtmlMarkup?>()
        val editor = HtmlMarkupEditor(HtmlMarkupDraft())
        val file = File("flow-v2", "flow.html", "HTML", "", htmlVersion = 2)
        setContent {
            HbTheme {
                val save = rememberHtmlMarkupSave(file, "chat", editor) { action ->
                    if (action is AiStudioAction.SaveHtmlMarkup) {
                        saved.set(action)
                        action.completion.complete(true)
                    }
                }
                Column(Modifier.fillMaxSize()) {
                    HtmlMarkupToolbar(editor)
                    HtmlMarkupSave(editor, true, save)
                    Box(Modifier.fillMaxWidth().weight(1f)) { HtmlMarkupOverlay(editor) }
                }
            }
        }

        onNodeWithText("Маркеры").performClick()
        runOnIdle {
            editor.useViewport(IntSize(480, 260))
            var command = ""
            editor.browser.execute = { command = it }
            editor.browser.capture = { ImageBitmap(960, 520) }
            editor.browser.pick(Offset(110f, 120f))
            val pickId = command.substringAfter("pick: ").substringBefore(',').toInt()
            editor.browser.receive(
                HtmlMarkupReportPrefix + """
                {"pick":$pickId,"targets":[
                    {"selector":"#cover","label":"Cover","left":30,"top":40,"right":180,"bottom":200},
                    {"selector":"#under","label":"Underlying button","left":50,"top":60,"right":160,"bottom":170}
                ]}
                """.trimIndent(),
            )
        }
        onNodeWithText("Cover").assertIsDisplayed()
        onNodeWithText("Underlying button").performClick()
        onNode(hasSetTextAction()).performTextReplacement("Добавить контраст")
        onNodeWithText("Сохранить").performClick()
        onNodeWithText("Черновик версии").assertIsDisplayed()
        onNodeWithContentDescription("Сохранить разметку").performClick()
        waitUntil(timeoutMillis = 5_000) { saved.get() != null }
        val markerOnly = assertNotNull(saved.getAndSet(null))
        assertEquals("flow-v2", markerOnly.fileId)
        assertEquals(
            AiStudioAction.SaveHtmlMarkup.Marker(1, "#under", "Добавить контраст"),
            markerOnly.markers.single(),
        )
        assertNull(markerOnly.png)

        onNodeWithText("Кисть").performClick()
        onRoot().performTouchInput { swipe(Offset(100f, 260f), Offset(240f, 320f)) }
        runOnIdle { assertTrue(editor.draft.strokes.isNotEmpty()) }
        onNodeWithContentDescription("Сохранить разметку").performClick()
        waitUntil(timeoutMillis = 5_000) { saved.get() != null }
        val request = assertNotNull(saved.get())
        assertEquals("flow-v2", request.fileId)
        assertEquals(markerOnly.markers, request.markers)
        assertNotNull(assertNotNull(request.png).thumbnail)
    }
}
