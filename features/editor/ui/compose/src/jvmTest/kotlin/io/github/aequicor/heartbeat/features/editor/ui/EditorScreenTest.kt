package io.github.aequicor.heartbeat.features.editor.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.editor.api.EditorAction
import io.github.aequicor.heartbeat.features.editor.api.EditorEffect
import io.github.aequicor.heartbeat.features.editor.api.EditorState
import io.github.aequicor.heartbeat.features.editor.api.EditorStore
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.jetbrains.skia.Image

@OptIn(ExperimentalTestApi::class)
internal class EditorScreenTest {
    @Test
    fun writingIsBlockedDuringLoadAndRetryUsesTheExistingStore() = runDesktopComposeUiTest(320, 600) {
        val store = Store()
        setContent {
            HbTheme(appearance = HbAppearance.Light) { EditorScreen(store) }
        }
        onNodeWithText("Сохранить").assertIsNotEnabled()
        runOnIdle { store.state.value = EditorState(isLoading = false, loadError = "Файл недоступен") }
        onNodeWithText("Файл недоступен").assertIsDisplayed()
        onNodeWithText("Сохранить").assertIsNotEnabled()
        onNodeWithText("Повторить").performClick()
        runOnIdle { assertEquals(listOf<EditorAction>(EditorAction.Reload), store.actions) }
    }

    @Test
    fun editingAndErrorsSurviveAppearanceChangesWithoutRepeatingSave() {
        for (width in listOf(320, 1280)) exercise(width)
    }

    private fun exercise(width: Int) = runDesktopComposeUiTest(width, 760) {
        val store = Store()
        store.state.value = EditorState(isLoading = false)
        var theme by mutableStateOf(HbAppearance.Light)
        setContent { HbTheme(appearance = theme) { EditorScreen(store) } }
        val title = onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("editor-title")))
        val body = onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("editor-body")))
        title.performTextInput("Обзор")
        body.performTextInput("Строка 1\nСтрока 2")
        onNodeWithText("Сохранить").performClick()
        onNodeWithText("Сохранение…").assertIsNotEnabled().performTouchInput { click() }
        runOnIdle {
            assertEquals(1, store.actions.count { it == EditorAction.Save })
            store.state.value = store.state.value.copy(isSaving = false, saveError = "Ошибка записи")
        }
        for (appearance in listOf(HbAppearance.Light, HbAppearance.Dark)) {
            runOnIdle { theme = appearance }
            title.assertTextContains("Обзор")
            body.assertTextContains("Строка 1\nСтрока 2")
            onNodeWithText("Ошибка записи").assertIsDisplayed()
            onNodeWithText("Сохранить").assertIsDisplayed()
            System.getenv("HEARTBEAT_EDITOR_CAPTURE_DIR")?.let { directory ->
                val target = File(directory).apply { mkdirs() }.resolve("editor-$width-$appearance.png")
                Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                    checkNotNull(image.encodeToData()).use { data -> target.writeBytes(data.bytes) }
                }
            }
        }
        onNodeWithText("Сохранить").performClick()
        runOnIdle { assertEquals(2, store.actions.count { it == EditorAction.Save }) }
    }

    private class Store : EditorStore {
        override val state = MutableStateFlow(EditorState())
        override val effects = emptyFlow<EditorEffect>()
        val actions = mutableListOf<EditorAction>()

        override fun dispatch(action: EditorAction) {
            actions += action
            state.value = when (action) {
                is EditorAction.TitleChanged -> state.value.copy(title = action.value)
                is EditorAction.ContentChanged -> state.value.copy(content = action.value)
                EditorAction.Reload -> state.value.copy(isLoading = true)
                EditorAction.Save -> state.value.copy(isSaving = true, saveError = null)
            }
        }
    }
}
