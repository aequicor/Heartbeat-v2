package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Chat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Draft
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerListTest : ComposerListFixture() {

    @Test
    fun sendingPreservesBothSeparatorsAndManualGapsInTheBubble() = runDesktopComposeUiTest(900, 600) {
        val source = "1) один\n7) два\n8. три\n12. четыре"
        val sent = mutableStateOf<User?>(null)
        val draft = MutableStateFlow(Draft("chat"))
        val chat = AiStudioScreenState(chat = Chat("chat", "Чат", "Проект"))
        var latest = ""
        setContent {
            HbTheme {
                val message = sent.value
                if (message == null) {
                    AuroraLowerControls(
                        chat, draft, rememberLazyListState(), showTail = false, touch = false,
                        maxPanelHeight = 500.dp, maxReferenceHeight = 300.dp,
                        onAction = {
                            when (it) {
                                is AiStudioAction.EditDraft -> latest = it.text
                                AiStudioAction.Send -> sent.value = User("first", "10:45", latest)
                                else -> Unit
                            }
                        },
                    )
                } else {
                    AuroraUserMarkdown(
                        message.text, message.markdownContent, touch = false, measureTimestampTail = false,
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        field.performTextInput(source)
        assertEquals(source, field.layout().renderedLines())
        field.key(Key.Enter)
        runOnIdle { assertEquals(source, sent.value?.text) }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("четыре")).fetchSemanticsNodes().isNotEmpty() }
        for (marker in listOf("1)", "7)", "8.", "12.")) onNodeWithText(marker).assertIsDisplayed()
    }

    @Test
    fun sourceNumbersAndAlignmentMatchTheSentMessage() {
        val source = "1) один\n1) два\n100) три\n101) четыре"
        val sent = runBlocking {
            parseReplyMarkdown(source).prepareRichDocument(FontFamily.Monospace, userMarkdown = source)
        }
        assertEquals(listOf("1)", "1)", "100)", "101)"), sent.blocks.single().listLabels)
        withList(source) { field, state ->
            val labels = listOf("один", "два", "три", "четыре")
            val initial = field.layout().getCursorRect(source.indexOf("один")).left
            for (label in labels) {
                state.edit { selection = TextRange(source.indexOf(label)) }
                val layout = field.layout()
                assertEquals(source, layout.renderedLines())
                for (word in labels) {
                    assertEquals(initial, layout.getCursorRect(source.indexOf(word)).left, 1f, word)
                }
            }
        }
    }

    @Test
    fun wordShortcutsIncludeTheNextPrefixAndItsFirstWord() {
        for (next in listOf("2) прп", "2. прп", "- [x] прп", "- прп")) {
            val source = "И это приводит к следующему выводу:\n1) весь мир фантик\n$next дальше"
            val anchor = source.indexOf("фантик")
            withList(source, anchor) { field, state ->
                for (modifier in listOf(Key.CtrlLeft, Key.MetaLeft)) {
                    state.edit { selection = TextRange(anchor) }
                    repeat(2) { field.key(Key.DirectionRight, modifier, Key.ShiftLeft) }
                    assertEquals(TextRange(anchor, source.indexOf(" дальше")), state.selection, next)
                    state.edit { selection = TextRange(source.lastIndexOf('\n')) }
                    field.key(Key.DirectionRight, modifier)
                    assertEquals(TextRange(source.indexOf(" дальше")), state.selection, next)
                }
            }
        }
    }

    @Test
    fun renumberingStopsAtAGapAndIsOneEdit() {
        val source = "1) А\n2) Б\n   - внутри\n3) В\n10) Г"
        val start = source.indexOf('\n')
        withList(source, start) { field, state ->
            field.key(Key.Enter, Key.ShiftLeft)
            assertEquals("1) А\n2) \n3) Б\n   - внутри\n4) В\n10) Г", state.text.toString())
            assertEquals(TextRange("1) А\n2) ".length), state.selection)
            field.key(Key.Z, Key.MetaLeft)
            assertEquals(source, state.text.toString())
            assertEquals(TextRange(start), state.selection)
        }
    }

    @Test
    fun aWiderNumberAlsoShiftsItsDescendantsAndStopsAtADifferentDelimiter() {
        val source = "8) А\n9) Б\n   - ребёнок\n     продолжение\n10) В\n11. другой"
        withList(source, source.indexOf('\n')) { field, state ->
            field.key(Key.Enter, Key.ShiftLeft)
            assertEquals(
                "8) А\n9) \n10) Б\n    - ребёнок\n      продолжение\n11) В\n11. другой",
                state.text.toString(),
            )
            field.key(Key.Z, Key.CtrlLeft)
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun emptyNestedBulletIsNotMistakenForAHeadingUnderline() = withList("- А\n  - ") { field, state ->
        field.key(Key.Enter, Key.ShiftLeft)
        assertEquals("- А\n- ", state.text.toString())
        field.key(Key.Enter, Key.ShiftLeft)
        assertEquals("- А\n", state.text.toString())
    }

    @Test
    fun quotedTasksKeepTheirPrefixAndCrLf() = withList("> - [x] А\r\n> - [X] Б") { field, state ->
        field.key(Key.Enter, Key.CtrlLeft)
        assertEquals("> - [x] А\r\n> - [X] Б\r\n> - [ ] ", state.text.toString())
    }

    @Test
    fun splitAndContinuationUseDistinctCommands() {
        val source = "2) частьвторая"
        withList(source, source.indexOf("вторая")) { field, state ->
            field.key(Key.Enter, Key.CtrlLeft)
            assertEquals("2) часть\n3) вторая", state.text.toString())
            field.key(Key.Z, Key.CtrlLeft)
            field.key(Key.Enter, Key.AltLeft)
            assertEquals("2) часть\n   вторая", state.text.toString())
            val layout = field.layout()
            val text = layout.layoutInput.text.text
            assertEquals(
                layout.getCursorRect(text.indexOf("часть")).left,
                layout.getCursorRect(text.indexOf("вторая")).left,
                1f,
            )
            state.edit { selection = TextRange(length) }
            field.key(Key.Enter, Key.ShiftLeft)
            assertEquals("2) часть\n   вторая\n3) ", state.text.toString())
        }
    }

    @Test
    fun completedTasksContinueUncheckedThenLeaveTheList() = withList("- [x] готово") { field, state ->
        field.key(Key.Enter, Key.ShiftLeft)
        assertEquals("- [x] готово\n- [ ] ", state.text.toString())
        field.key(Key.Enter, Key.ShiftLeft)
        assertEquals("- [x] готово\n", state.text.toString())
    }

    @Test
    fun backspaceRemovesThePrefixButAnInnerBackspaceOnlyDeletesOneCharacter() {
        val source = "1) А\n2) текст"
        withList(source, source.indexOf("текст")) { field, state ->
            field.key(Key.Backspace)
            assertEquals("1) А\nтекст", state.text.toString())
            field.key(Key.Z, Key.CtrlLeft)
            state.edit { selection = TextRange(source.indexOf("2)") + 1) }
            field.key(Key.Backspace)
            assertEquals("1) А\n) текст", state.text.toString())
        }
    }

    @Test
    fun movingAParentAlsoMovesItsChildrenOnceAndPreservesDirection() {
        val source = "- А\n- Б\n  - В\n- Г\n- Д"
        val start = source.indexOf("Б")
        val end = source.indexOf("Г") + 1
        withList(source) { field, state ->
            state.edit { selection = TextRange(end, start) }
            field.key(Key.Tab)
            assertEquals("- А\n  - Б\n    - В\n  - Г\n- Д", state.text.toString())
            assertEquals(TextRange(end + 6, start + 2), state.selection)
            field.key(Key.Tab, Key.ShiftLeft)
            assertEquals(source, state.text.toString())
            assertEquals(TextRange(end, start), state.selection)
        }
    }

    @Test
    fun emptyNestedItemMovesUpBeforeExiting() = withList("- А\n  - Б\n  - ") { field, state ->
        field.key(Key.Enter, Key.ShiftLeft)
        assertEquals("- А\n  - Б\n- ", state.text.toString())
        field.key(Key.Enter, Key.ShiftLeft)
        assertEquals("- А\n  - Б\n", state.text.toString())
    }

    @Test
    fun codeAndNumericTextDoNotContinue() {
        for (source in listOf("3.14", "1)без пробела", "```kt\n1) текст")) {
            withList(source) { field, state ->
                field.key(Key.Enter, Key.ShiftLeft)
                assertEquals("$source\n", state.text.toString())
            }
        }
    }

    @Test
    fun wordMovementWithinTheMarkerKeepsSourceOffsets() = withList("10) слово", 0) { field, state ->
        repeat(4) { index ->
            field.key(Key.DirectionRight)
            assertEquals(TextRange(index + 1), state.selection)
        }
        field.performTextInput("новое ")
        assertEquals("10) новое слово", state.text.toString())
    }

    @Test
    fun everyCheckboxOffsetIsValidEvenBesideAParagraphStyle() {
        val source = "- [x] Сделано\n- [ ] Проверить\n- Затем"
        withList(source, 3) { field, state ->
            val content = source.indexOf("Сделано")
            val layout = field.layout()
            assertTrue(layout.layoutInput.text.text.startsWith("☑ Сделано"))
            for (offset in 0 until content) {
                state.edit { selection = TextRange(offset) }
                assertEquals(layout.layoutInput.text, field.layout().layoutInput.text)
            }
            state.edit { selection = TextRange(content) }
            field.key(Key.DirectionDown)
            assertEquals(TextRange(source.indexOf("Проверить")), state.selection)
            state.edit { selection = TextRange(0, source.length) }
            field.performTextInput("замена")
            assertEquals("замена", state.text.toString())
            field.key(Key.Z, Key.CtrlLeft)
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun taskPrefixesRemainReachableWhenTheFirstVisibleRowIsATask() {
        val source = "- [x] Один\n".repeat(120) + "- [ ] Последний"
        val offset = source.lastIndexOf("[ ]") + 1
        withList(source, offset) { field, state ->
            val layout = field.layout()
            assertTrue(layout.layoutInput.text.text.endsWith("☐ Последний"))
            field.key(Key.DirectionUp)
            assertTrue(state.selection.end < offset)
            field.key(Key.DirectionDown, Key.ShiftLeft)
            assertTrue(!state.selection.collapsed)
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun indentedFencesHaveNoExtraRowsBetweenListItems() {
        val source = "- А\n  ```kt\n  val n = 42\n  ```\n- Б\n  ```js\n  let x = 1\n  ```\n- В"
        withList(source) { field, state ->
            assertEquals(source.lines().size, field.layout().lineCount)
            state.edit { selection = TextRange(source.indexOf("val")) }
            assertEquals(source.lines().size, field.layout().lineCount)
            state.edit { selection = TextRange(source.indexOf("let")) }
            assertEquals(source.lines().size, field.layout().lineCount)
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun orderedCheckboxLeavesTheNumberEditable() = withList("12) [x] задача", 0) { field, state ->
        assertEquals("12) ☑ задача", field.layout().layoutInput.text.text)
        field.key(Key.DirectionRight)
        assertEquals(TextRange(1), state.selection)
        field.key(Key.Backspace)
        assertEquals("2) [x] задача", state.text.toString())
    }

    @Test
    fun enterOnABlankHangingLineStillContinuesTheParent() = withList("2) слово") { field, state ->
        val column = field.layout().getCursorRect("2) ".length).left
        field.key(Key.Enter, Key.AltLeft)
        assertEquals("2) слово\n   ", state.text.toString())
        val blank = field.layout()
        assertEquals(column, blank.getCursorRect(blank.layoutInput.text.length).left, 1f)
        field.key(Key.Enter, Key.ShiftLeft)
        assertEquals("2) слово\n   \n3) ", state.text.toString())
        assertEquals(TextRange(state.text.length), state.selection)
    }

    @Test
    fun parentWithNoTextKeepsItsOwnMarkerAndTheChildGetsJustOne() {
        val source = "1) \n   - ребёнок"
        val sent = runBlocking {
            parseReplyMarkdown(source).prepareRichDocument(FontFamily.Monospace, userMarkdown = source)
        }.blocks.single()
        assertEquals(listOf("1)"), sent.listLabels)
        assertEquals(listOf("◦"), sent.children.single().single().listLabels)
        withList(source) { field, _ ->
            assertEquals("1) \n   ◦ ребёнок", field.layout().renderedLines())
        }
    }

    @Test
    fun optionEnterKeepsTheTextColumnAndSkipsTheIndentInBothDirections() {
        for (source in listOf("1) слово\n2) дальше", "- слово", "- [x] слово", "100. слово", "- А\n  - слово")) {
            val before = source.indexOf("слово") + "слово".length
            withList(source, before) { field, state ->
                val initial = field.layout()
                val x = initial.getCursorRect(initial.layoutInput.text.text.indexOf("слово")).left
                field.key(Key.Enter, Key.AltLeft)
                val blank = field.layout()
                val line = initial.getLineForOffset(initial.layoutInput.text.text.indexOf("слово")) + 1
                val after = state.selection.end
                assertEquals(TextRange(after), state.selection)
                assertEquals(x, blank.getCursorRect(blank.getLineStart(line)).left, 1f, source)
                field.key(Key.DirectionLeft)
                assertEquals(TextRange(before), state.selection, source)
                field.key(Key.DirectionRight)
                assertEquals(TextRange(after), state.selection, source)
                field.key(Key.DirectionLeft, Key.ShiftLeft)
                assertEquals(TextRange(after, before), state.selection, source)
                field.key(Key.DirectionRight, Key.ShiftLeft)
                assertEquals(TextRange(after), state.selection, source)
                field.performTextInput("новое")
                val typed = field.layout()
                val first = typed.getCursorRect(typed.layoutInput.text.text.indexOf("новое"))
                assertEquals(x, first.left, 1f, source)
                field.performMouseInput { click(first.center.copy(x = 1f)) }
                assertEquals(TextRange(after), state.selection, source)
                field.key(Key.Backspace)
                assertEquals(source.replace("слово", "словоновое"), state.text.toString(), source)
                assertEquals(TextRange(before), state.selection, source)
            }
        }
    }

    @Test
    fun optionEnterWorksBeforeAnyTextAndAfterSeveralBreaks() {
        withList("1) первый\n2) ") { field, state ->
            val x = field.layout().getCursorRect("1) ".length).left
            repeat(2) {
                field.key(Key.Enter, Key.AltLeft)
                val layout = field.layout()
                assertEquals(x, layout.getCursorRect(layout.layoutInput.text.length).left, 1f)
            }
            field.performTextInput("дальше")
            val layout = field.layout()
            assertEquals(x, layout.getCursorRect(layout.layoutInput.text.text.indexOf("дальше")).left, 1f)
            field.key(Key.Enter, Key.ShiftLeft)
            assertEquals("1) первый\n2) \n   \n   дальше\n3) ", state.text.toString())
        }
    }

    @Test
    fun optionEnterAndDeleteBetweenListItemsRestoreTheOriginalSource() {
        val source = "1) первый\r\n2) второй"
        val before = source.indexOf('\r')
        withList(source, before) { field, state ->
            field.key(Key.Enter, Key.AltLeft)
            assertEquals("1) первый\r\n   \r\n2) второй", state.text.toString())
            field.key(Key.DirectionLeft)
            assertEquals(TextRange(before), state.selection)
            field.key(Key.Delete)
            assertEquals(source, state.text.toString())
            assertEquals(TextRange(before), state.selection)
            field.key(Key.Z, Key.MetaLeft)
            assertEquals("1) первый\r\n   \r\n2) второй", state.text.toString())
        }
    }

    @Test
    fun wordDeletionNeverLeavesPartOfTheHangingIndent() {
        val source = "1) один\n   два"
        val before = source.indexOf('\n')
        val after = source.indexOf("два")
        withList(source, after) { field, state ->
            field.key(Key.DirectionLeft, Key.MetaLeft, Key.ShiftLeft)
            assertEquals(TextRange(after, before), state.selection)
            field.key(Key.DirectionRight)
            field.key(Key.Backspace, Key.MetaLeft)
            assertEquals("1) одиндва", state.text.toString())
            field.key(Key.Z, Key.MetaLeft)
            state.edit { selection = TextRange(before) }
            field.key(Key.Delete, Key.CtrlLeft)
            assertEquals("1) одиндва", state.text.toString())
        }
    }

    @Test
    fun aClickAtTheLeftEdgeOfAnEmptyContinuationCannotMoveIntoItsIndent() {
        for (suffix in listOf("", "\n2) дальше")) {
            val source = "1) слово"
            withList(source + suffix, source.length) { field, state ->
                field.key(Key.Enter, Key.AltLeft)
                val after = state.selection
                field.key(Key.DirectionLeft)
                val line = field.layout().getCursorRect(field.layout().getLineStart(1))
                field.performMouseInput { click(line.center.copy(x = 1f)) }
                assertEquals(after, state.selection, suffix)
                field.performTextInput("новое")
                assertEquals("$source\n   новое$suffix", state.text.toString())
            }
        }
    }

    @Test
    fun backspaceRemovesTheWholeNewMarkerBeforeFollowingText() {
        for ((last, next) in listOf("2) два" to "3) ", "9. два" to "10. ", "- два" to "- ", "- [x] два" to "- [ ] ")) {
            for (tail in listOf("\nДальше", "\n\nДальше", "  \nДальше", " дальше")) {
                withList(last + tail, last.length) { field, state ->
                    field.key(Key.Enter, Key.ShiftLeft)
                    val inserted = "$last\n$next"
                    assertEquals(inserted + tail, state.text.toString())
                    field.key(Key.Backspace)
                    assertEquals("$last\n$tail", state.text.toString())
                    assertEquals(TextRange(last.length + 1), state.selection)
                    field.key(Key.Z, Key.MetaLeft)
                    assertEquals(inserted + tail, state.text.toString())
                    assertEquals(TextRange(inserted.length), state.selection)
                }
            }
        }
    }

    @Test
    fun rapidBackspaceWhileShiftIsStillDownRemovesTheNewMarkerOnce() {
        val source = "1) один\n2) два"
        withList("$source\nДальше", source.length) { field, state ->
            field.performKeyInput {
                keyDown(Key.ShiftLeft)
                pressKey(Key.Enter)
                pressKey(Key.Backspace)
                keyUp(Key.ShiftLeft)
            }
            assertEquals("$source\n\nДальше", state.text.toString())
            assertEquals(TextRange(source.length + 1), state.selection)
        }
    }

    @Test
    fun removingANewItemPreservesAManualGapAndTextLookingLikeATask() {
        val item = "1) первый"
        for (tail in listOf("\n3) дальше", "\n2) второй\n4) дальше", "[x] текст")) {
            withList(item + tail, item.length) { field, state ->
                field.key(Key.Enter, Key.CtrlLeft)
                field.key(Key.Backspace)
                assertEquals("$item\n$tail", state.text.toString())
                assertEquals(TextRange(item.length + 1), state.selection)
            }
        }
    }

    @Test
    fun removingFourthItemAfterContinuationLeavesTheNextParagraphOutside() {
        val list = "1) один\n2) ава\n3) авававав\n     вваав"
        for (modifier in listOf(Key.CtrlLeft, Key.ShiftLeft)) {
            withList("$list\nПривет", list.length) { field, state ->
                field.performKeyInput {
                    keyDown(modifier)
                    pressKey(Key.Enter)
                    pressKey(Key.Backspace)
                    keyUp(modifier)
                }
                assertEquals("$list\n\nПривет", state.text.toString())
                field.key(Key.Backspace)
                assertEquals("$list\nПривет", state.text.toString())
                assertEquals(0f, field.layout().getLineLeft(4), 1f)
            }
        }
    }

    @Test
    fun onlyIndentedTextContinuesTheLastItemInBothViews() {
        val source = "1) один\n2) ава\n3) авававав\n     вваав\n   sadasda\nПривет"
        withList(source) { field, _ ->
            val layout = field.layout()
            fun x(word: String) = layout.getCursorRect(layout.layoutInput.text.text.indexOf(word)).left
            assertEquals(x("авававав"), x("вваав"), 1f)
            assertEquals(x("вваав"), x("sadasda"), 1f)
            assertEquals(0f, x("Привет"), 1f)
        }
        val sent = runBlocking {
            parseReplyMarkdown(source).prepareRichDocument(FontFamily.Monospace, userMarkdown = source)
        }
        assertEquals("Привет", sent.blocks.last().text.text)
    }

    @Test
    fun backspaceAlsoClearsAnEmptyNumberWithoutItsTrailingSpace() {
        val list = "1) один\n2) ава\n3) авававав\n   вваав\n"
        withList("${list}4)\n\nПривет", list.length + 2) { field, state ->
            field.key(Key.Backspace)
            assertEquals("$list\n\nПривет", state.text.toString())
        }
    }

    @Test
    fun typingSpaceRightAfterAnAutomaticSpaceKeepsOneSeparator() {
        for (number in listOf("1", "12")) {
            withList("") { field, state ->
                field.performTextInput(number)
                field.performTextInput(")")
                val marker = "$number) "
                assertEquals(marker, state.text.toString())
                field.performTextInput(" ")
                assertEquals(marker, state.text.toString())
                assertEquals(TextRange(marker.length), state.selection)
                field.performTextInput("слово")
                field.performTextInput(" ")
                field.performTextInput(" ")
                assertEquals("${marker}слово  ", state.text.toString())
            }
        }
    }

    @Test
    fun automaticSpaceIsConsumedOnceAndOnlyAtTheInsertionPoint() {
        withList("1") { field, state ->
            field.performTextInput(")")
            repeat(2) { field.performTextInput(" ") }
            assertEquals("1)  ", state.text.toString())
        }
        withList("1") { field, state ->
            field.performTextInput(")")
            field.key(Key.DirectionLeft)
            field.performTextInput(" ")
            assertEquals("1)  ", state.text.toString())
        }
    }
}
