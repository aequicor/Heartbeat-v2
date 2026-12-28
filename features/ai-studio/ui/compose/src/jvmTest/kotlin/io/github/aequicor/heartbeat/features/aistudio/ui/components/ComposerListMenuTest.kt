package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerListMenuTest : ComposerListFixture() {
    @Test
    fun rightClickOffersAllNineStylesAndPreservesTheLetter() {
        val source = "VIII. слово\nIX. другое"
        withMenu(source, source.indexOf("во")) { field, state ->
            field.open("VIII")
            for (style in ComposerListStyle.entries) onNodeWithText(style.title).assertExists()
            onNodeWithText("Арабские", substring = true).performClick()
            waitForIdle()
            field.assertIsFocused()
            field.performTextInput("X")
            assertEquals("1. слоXво\n2. другое", state.text.toString())
            field.key(Key.Z, Key.CtrlLeft)
            field.key(Key.Z, Key.CtrlLeft)
            assertEquals(source, state.text.toString())
            assertEquals(TextRange(source.indexOf("во")), state.selection)
        }
    }

    @Test
    fun restartOnlyChangesTheContinuousSuffix() {
        val source = "1) А\n2) Б\n3) В\n10) Г"
        withMenu(source, 0) { field, state ->
            field.open("2)")
            onNodeWithText("Начать с…").performClick()
            waitForIdle()
            waitForIdle()
            onNodeWithContentDescription("Начальное значение").performTextInput("5")
            onNodeWithText("Применить").performClick()
            waitForIdle()
            assertEquals("1) А\n5) Б\n6) В\n10) Г", state.text.toString())
        }
    }

    @Test
    fun taskContextDoesNotToggle() = withMenu("- [x] задача", 0) { field, state ->
        field.open("☑")
        onNodeWithText("Начать с…").assertIsNotEnabled()
        assertEquals("- [x] задача", state.text.toString())
    }

    @Test
    fun explicitRomanChoiceBeatsLatinNeighbours() {
        val source = "h) А\ni) Б"
        withMenu(source, source.length) { field, state ->
            field.open("i)")
            onNodeWithText("Римские").performClick()
            field.key(Key.Enter, Key.ShiftLeft)
            assertEquals("$source\nii) ", state.text.toString())
        }
    }

    @Test
    fun escapeCancelsStyleChoiceWithoutChangingSelectionOrHistory() {
        val source = "I. А\nII. Б"
        withMenu(source, source.length) { field, state ->
            val range = TextRange(source.length, 0)
            state.edit { selection = range }
            field.open("II.")
            onNodeWithText("Авто").performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            onNodeWithText("Начать с…").assertDoesNotExist()
            assertEquals(range, state.selection)
            assertEquals(source, state.text.toString())
            field.assertIsFocused()
            field.key(Key.Z, Key.MetaLeft)
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun styleAppliesOnlyToSiblingsWithinOneParent() {
        val source = "1. А\n   а) первый\n   б) второй\n2. Б\n   а) другой"
        withMenu(source, source.indexOf("второй")) { field, state ->
            field.open("б)")
            onNodeWithText("Латинские прописные").performClick()
            waitForIdle()
            assertEquals("1. А\n   A. первый\n   B. второй\n2. Б\n   а) другой", state.text.toString())
        }
    }

    @Test
    fun keyboardOpensTheSameMenu() = withMenu("1. А", 1) { field, _ ->
        field.key(Key.F10, Key.ShiftLeft)
        onNodeWithText("Начать с…").assertExists()
        onNodeWithText("Авто").performKeyInput { pressKey(Key.Escape) }
        field.assertIsFocused()
    }

    @Test
    fun longPressOnTaskOffersStylesWithoutToggling() = withMenu("- [x] задача", 0) { field, state ->
        val point = field.layout().getBoundingBox(0).center
        field.performTouchInput { longClick(point) }
        onNodeWithText("Арабские").assertExists()
        assertEquals("- [x] задача", state.text.toString())
    }

    @Test
    fun delimiterIsIndependentOfAlphabetAndStart() = withMenu("C) А\nD) Б\nK) В", 0) { field, state ->
        field.open("D)")
        onNodeWithText("Разделитель «.»").performClick()
        assertEquals("C. А\nD. Б\nK) В", state.text.toString())
    }

    @Test
    fun invalidRomanStartKeepsDialogOpenUntilCorrected() {
        val source = "I. первый\nII. второй"
        withMenu(source, 4) { field, state ->
            field.open("I.")
            onNodeWithText("Начать с…").performClick()
            val start = onNodeWithContentDescription("Начальное значение")
            start.performTextInput("IIV")
            onNodeWithText("Применить").performClick()
            onNodeWithText("Введите положительное число или маркер выбранного стиля").assertExists()
            assertEquals(source, state.text.toString())
            start.performTextReplacement("IV")
            onNodeWithText("Применить").performClick()
            waitForIdle()
            field.assertIsFocused()
            assertEquals("IV. первый\nV. второй", state.text.toString())
            assertEquals(TextRange(5), state.selection)
            field.key(Key.Z, Key.MetaLeft)
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun changingRomanStartMovesChildAndCaretAsOneUndoStep() {
        val source = "VIII. первый\n      - ребёнок\nIX. второй"
        val changed = "IV. первый\n    - ребёнок\nV. второй"
        withMenu(source, source.indexOf("тор")) { field, state ->
            field.open("VIII.")
            onNodeWithText("Начать с…").performClick()
            onNodeWithContentDescription("Начальное значение").performTextInput("IV")
            onNodeWithText("Применить").performClick()
            waitForIdle()
            assertEquals(changed, state.text.toString())
            assertEquals(TextRange(changed.indexOf("тор")), state.selection)
            field.key(Key.Z, Key.MetaLeft)
            assertEquals(source, state.text.toString())
            assertEquals(TextRange(source.indexOf("тор")), state.selection)
            field.key(Key.Z, Key.MetaLeft, Key.ShiftLeft)
            assertEquals(changed, state.text.toString())
            assertEquals(TextRange(changed.indexOf("тор")), state.selection)
        }
    }

    @Test
    fun romanOverflowPromptsWithoutEditingTheSelection() {
        for (source in listOf("MMMCMXCIX. конец", "MMMCMXCVIII. до\nMMMCMXCIX. конец")) {
            val caret = source.substringBefore('\n').length
            withMenu(source, caret) { field, state ->
                field.key(Key.Enter, Key.ShiftLeft)
                onNodeWithText("Достигнут предел 3999").assertExists()
                assertEquals(source, state.text.toString())
                assertEquals(TextRange(caret), state.selection)
                onNodeWithText("Сменить стиль").performClick()
                onNodeWithText("Арабские").assertExists()
                assertEquals(source, state.text.toString())
                onNodeWithText("Авто").performKeyInput { pressKey(Key.Escape) }
                assertEquals(TextRange(caret), state.selection)
            }
        }
    }

    @Test
    fun aTaskKeepsItsCheckboxUntilExplicitRemoval() {
        val source = "- [x] Готово\n  - [ ] ребёнок"
        withMenu(source, source.indexOf("Готово")) { field, state ->
            field.open("☑")
            onNodeWithText("Арабские").performClick()
            waitForIdle()
            val numbered = "1. [x] Готово\n   - [ ] ребёнок"
            assertEquals(numbered, state.text.toString())
            val layout = field.layout()
            val check = layout.getBoundingBox(layout.layoutInput.text.text.indexOf("☑")).center
            field.performMouseInput { click(check) }
            assertEquals(numbered.replace("[x]", "[ ]"), state.text.toString())
            field.key(Key.Z, Key.MetaLeft)
            field.open("1.")
            onNodeWithText("Задачи").performClick()
            waitForIdle()
            assertEquals(source, state.text.toString())
            field.open("☑")
            onNodeWithText("Убрать флажки").performClick()
            waitForIdle()
            assertEquals("- Готово\n  - [ ] ребёнок", state.text.toString())
            field.key(Key.Z, Key.MetaLeft)
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun anInitialCanBeExplicitlyConfirmedFromTheMenu() {
        val source = "А. Пушкин"
        withMenu(source, source.length) { field, state ->
            assertEquals(0f, field.layout().getLineLeft(0), 1f)
            field.open("А.")
            onNodeWithText("Кириллица").performClick()
            waitForIdle()
            assertEquals("а) Пушкин", state.text.toString())
            assertEquals(16f, field.layout().getLineLeft(0), 1f)
        }
    }

    @Test
    fun explicitLetterStyleSurvivesReopeningOnlyItsOwnDraft() = runDesktopComposeUiTest(900, 800) {
        val original = "i. пункт"
        val id = "fixture-${java.util.UUID.randomUUID()}"
        val active = mutableStateOf(id)
        val editor = mutableStateOf(TextFieldState(original))
        setContent {
            HbTheme {
                key(active.value) {
                    AuroraMarkdownField(
                        editor.value, {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                        referenceDraftId = active.value, referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(600.dp), listChoiceId = active.value,
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        fun focus() = field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        focus()
        field.open("i.")
        onNodeWithText("Латинские").performClick()
        waitForIdle()
        assertEquals(original, editor.value.text.toString())
        for (draft in listOf("$id-copy", id)) {
            runOnIdle {
                active.value = draft
                editor.value = TextFieldState(original)
            }
            focus()
            field.key(Key.Enter, Key.ShiftLeft)
            val next = if (draft == id) "j." else "ii."
            assertEquals("$original\n$next ", editor.value.text.toString())
            editor.value.edit { replace(0, length, "") }
            waitForIdle()
        }
    }

    private fun SemanticsNodeInteraction.open(marker: String) {
        val layout = layout()
        val point = layout.getBoundingBox(layout.layoutInput.text.text.indexOf(marker)).center
        performMouseInput { rightClick(point) }
    }

    private fun withMenu(
        source: String,
        caret: Int,
        verify: ComposeUiTest.(SemanticsNodeInteraction, TextFieldState) -> Unit,
    ) = runDesktopComposeUiTest(900, 840) {
        val state = TextFieldState(source, TextRange(caret))
        setContent {
            HbTheme {
                AuroraMarkdownField(
                    state, {}, touch = false, canSend = true, maxTextHeight = 340.dp, focused = true,
                    referenceDraftId = "test", referenceProjectId = null, references = null, onAction = {},
                    modifier = Modifier.width(620.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        verify(field, state)
    }
}
