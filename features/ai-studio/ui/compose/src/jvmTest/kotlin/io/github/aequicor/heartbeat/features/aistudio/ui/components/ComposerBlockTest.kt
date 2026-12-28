package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.asAwtTransferable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlinx.coroutines.CompletableDeferred
import java.awt.datatransfer.DataFlavor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
internal class ComposerBlockTest {

    @Test
    fun arrowsFocusTheTableAndMovePastItWithoutEditing() = withField(Table) { field, state ->
        awaitText("два")
        assertTrue("| --- |" !in field.display())
        field.performKeyInput { pressKey(Key.DirectionUp) }
        assertEquals(TextRange(Table.indexOf('|')), state.selection)
        field.performKeyInput { pressKey(Key.DirectionUp) }
        assertEquals(TextRange.Zero, state.selection)
        field.performKeyInput { pressKey(Key.DirectionDown) }
        assertEquals(TextRange(Table.indexOf('|')), state.selection)
        field.performKeyInput { pressKey(Key.DirectionDown) }
        assertEquals(TextRange(Table.indexOf("После")), state.selection)
        assertEquals(Table, state.text.toString())
    }

    @Test
    fun cellClickTargetsTheSourceAndEscapePreservesChanges() = withField(Table) { field, state ->
        awaitText("два")
        onNodeWithText("два", useUnmergedTree = true).performMouseInput { click(center) }
        assertEquals(TextRange(Table.indexOf("два")), state.selection)
        assertTrue("| --- |" in field.display())
        field.performTextInput("ещё ")
        field.performKeyInput { pressKey(Key.Escape) }
        awaitText("ещё два")
        assertEquals(Table.replace("два", "ещё два"), state.text.toString())
        assertTrue("| --- |" !in field.display())
    }

    @Test
    fun shiftDownIncludesTheEntireTableAndNoFollowingText() = withField(Table) { field, state ->
        awaitText("два")
        state.edit { selection = TextRange(0) }
        field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.DirectionDown); keyUp(Key.ShiftLeft) }
        assertEquals(TextRange(0, Table.lastIndexOf('|') + 1), state.selection)
        assertTrue("| --- |" !in field.display())
        assertEquals(Table, state.text.toString())
    }

    @Test
    fun diagramRemembersTheLastEditingPosition() = withField(Diagram) { field, state ->
        awaitText("Mermaid")
        field.performKeyInput { pressKey(Key.DirectionUp); pressKey(Key.F2) }
        assertTrue("graph LR" in field.display())
        val offset = Diagram.indexOf("B")
        state.edit { selection = TextRange(offset) }
        field.performKeyInput { pressKey(Key.Escape) }
        awaitText("Mermaid")
        field.performKeyInput { pressKey(Key.F2) }
        assertEquals(TextRange(offset), state.selection)
        assertEquals(Diagram, state.text.toString())
    }

    @Test
    fun failedDiagramKeepsItsSourceAndRecoversAfterEditing() = withField(
        Diagram.replace("B", "invalid"),
    ) { field, state ->
        awaitText("Mermaid · Ошибка в строке 2")
        assertTrue("A-->invalid" in field.display())
        state.edit {
            val start = originalText.indexOf("invalid")
            replace(start, start + "invalid".length, "B")
            selection = TextRange(length)
        }
        awaitText("Mermaid")
        assertTrue("graph LR" !in field.display())
    }

    @Test
    fun invalidTableStaysEditable() = withField("До\n| Имя | Дата |\n| --- | : |\n| раз | два |\nПосле") { field, _ ->
        awaitText("Проверьте строку разделителей таблицы")
        assertTrue("| раз | два |" in field.display())
    }

    @Test
    fun draggingAcrossATableCopiesTheSourceAndDoesNotActivateIt() {
        var copied: String? = null
        withField(Table, onCopy = { copied = it }) { field, state ->
            awaitText("два")
            val layout = field.layout()
            val start = layout.getCursorRect(1).center
            val last = layout.getCursorRect(layout.layoutInput.text.text.indexOf("После") + 2).center
            field.performMouseInput {
                moveTo(start)
                press()
                moveTo(last)
                release()
            }
            val selection = TextRange(1, Table.indexOf("После") + 2)
            assertEquals(selection, state.selection)
            assertTrue("| --- |" !in field.display())
            field.performSemanticsAction(SemanticsActions.CopyText) { assertTrue(it()) }
            waitUntil(timeoutMillis = 3_000) { copied != null }
            assertEquals(Table.substring(selection.start, selection.end), copied)
        }
    }

    @Test
    fun anEditedDiagramCannotPublishItsStaleBitmap() {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val cache = AuroraDiagramPreviews { _, text, _, _ ->
            if ("invalid" in text) throw MermaidSyntaxException(2)
            started.complete(Unit)
            release.await()
            RenderedDiagram(ImageBitmap(140, 80), Size(140f, 80f), byteArrayOf())
        }
        withField(Diagram, cache) { field, state ->
            waitUntil(timeoutMillis = 3_000) { started.isCompleted }
            assertTrue("graph LR" in field.display())
            val changed = Diagram.replace("B", "invalid")
            state.edit {
                replace(0, length, changed)
                selection = TextRange(length)
            }
            waitForIdle()
            release.complete(Unit)
            awaitText("Mermaid · Ошибка в строке 2")
            assertTrue("A-->invalid" in field.display())
            assertTrue(onAllNodesWithText("Mermaid", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
            assertEquals(changed, state.text.toString())
        }
    }

    @Test
    fun onlyTheClickedBlockRevealsItsSource() = withField("$Table\n\n$Diagram") { field, _ ->
        awaitText("Mermaid")
        awaitText("два")
        onNodeWithText("два", useUnmergedTree = true).performMouseInput { click(center) }
        assertTrue("| --- |" in field.display())
        assertTrue("graph LR" !in field.display())
        awaitText("Mermaid")
    }

    @Test
    fun diagramCaretTracksEditsBeforeTheBlock() = withField(Diagram) { field, state ->
        awaitText("Mermaid")
        field.performKeyInput { pressKey(Key.DirectionUp); pressKey(Key.F2) }
        val offset = Diagram.indexOf("B")
        state.edit { selection = TextRange(offset) }
        field.performKeyInput { pressKey(Key.Escape) }
        awaitText("Mermaid")
        val prefix = "Текст "
        state.edit { selection = TextRange(0) }
        field.performTextInput(prefix)
        awaitText("Mermaid")
        field.performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.F2) }
        assertEquals(TextRange(offset + prefix.length), state.selection)
        assertEquals(prefix + Diagram, state.text.toString())
    }

    @Test
    fun typingAtTheEndOfAnOpenTableDoesNotReplaceTheEditableSource() {
        val source = Table.substringBefore("два") + "два"
        withField(source) { field, state ->
            awaitText("два")
            field.performKeyInput { pressKey(Key.F2) }
            field.performTextInput("жды")
            assertTrue("дважды" in field.display())
            field.performTextInput(" |")
            assertEquals("${source}жды |", state.text.toString())
            assertTrue("дважды" in field.display())
            field.performKeyInput { pressKey(Key.Escape) }
            awaitText("дважды")
        }
    }

    @Test
    fun aLongTableCanBeEditedAndSentAcrossLayoutWindows() {
        val source = "| Поле | Значение |\n| --- | --- |\n" +
            (1..180).joinToString("\n") { "| Номер $it | $it |" } + "\nПосле"
        val messages = mutableListOf<String>()
        withField(source, onSend = messages::add) { field, state ->
            field.performTextInput("!")
            assertEquals("$source!", state.text.toString())
            field.performKeyInput { pressKey(Key.Enter) }
            assertEquals(listOf("$source!"), messages)
        }
    }

    @Test
    fun longTableHasAnAtomicPreviewAndABoundedEditor() {
        val source = "| Поле | Значение |\n| --- | --- |\n" +
            (1..180).joinToString("\n") { "| Номер $it | $it |" } + "\nПосле"
        withField(source) { field, state ->
            awaitText("Поле")
            assertTrue("Номер 180" !in field.display())
            field.performKeyInput { pressKey(Key.DirectionUp); pressKey(Key.F2) }
            assertTrue("| Поле |" in field.display())
            assertTrue(field.display().length < source.length)
            state.edit { selection = TextRange(source.indexOf("Номер 95")) }
            field.performTextInput("Изменён ")
            val edited = source.replace("Номер 95", "Изменён Номер 95")
            assertEquals(edited, state.text.toString())
            assertTrue("Изменён Номер 95" in field.display())
            field.performKeyInput { pressKey(Key.Escape) }
            awaitText("Поле")
            field.performKeyInput { pressKey(Key.F2) }
            assertEquals(TextRange(edited.indexOf("Номер 95")), state.selection)
            assertTrue("Изменён Номер 95" in field.display())
        }
    }

    @Test
    fun aLongTableIsNotBoundByTheDiagramRendererLimit() {
        val cell = "текст ".repeat(24)
        val source = "| Имя | Значение |\n| --- | --- |\n" +
            (1..250).joinToString("\n") { "| Номер $it | $cell |" } + "\nПосле"
        withField(source) { field, state ->
            awaitText("Имя")
            assertTrue("Номер 250" !in field.display())
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun nestedBlocksKeepTheirContainerAndTargetCell() {
        val source = "> ```mermaid\n> graph LR\n> A --> B\n> ```\n\n" +
            "- Пункт\n\n  | Имя | Дата |\n  | --- | --- |\n  | раз | два |\n- Следующий"
        withField(source) { field, state ->
            awaitText("Mermaid")
            awaitText("два")
            assertTrue("Пункт" in field.display())
            assertTrue("Следующий" in field.display())
            onNodeWithText("два", useUnmergedTree = true).performMouseInput { click(center) }
            assertEquals(TextRange(source.indexOf("два")), state.selection)
            assertTrue("| --- |" in field.display())
            assertTrue("graph LR" !in field.display())
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun aFinishedDiagramLeavesAnyLinkDefinitionOutsideItsSelection() {
        val definition = "[doc]: https://example.org"
        val source = Diagram.replace("После", "\n$definition\n\nПосле")
        withField(source) { field, state ->
            awaitText("Mermaid")
            assertTrue(definition in field.display())
            state.edit { selection = TextRange(0) }
            field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.DirectionDown); keyUp(Key.ShiftLeft) }
            assertEquals(TextRange(0, source.lastIndexOf("```") + 3), state.selection)
            field.performKeyInput { pressKey(Key.Backspace) }
            assertEquals("\n\n$definition\n\nПосле", state.text.toString())
        }
    }

    @Test
    fun extendingASelectionOutOfAnEditedTableKeepsItsSourceVisible() = withField(Table) { field, state ->
        awaitText("два")
        onNodeWithText("два", useUnmergedTree = true).performMouseInput { click(center) }
        state.edit { selection = TextRange(Table.indexOf("два"), Table.length) }
        assertTrue("| --- |" in field.display())
        assertEquals(Table, state.text.toString())
    }

    @Test
    fun focusedTableSelectsExactlyOnceInEitherDirection() {
        val first = Table.indexOf('|')
        val last = Table.lastIndexOf('|') + 1
        for (key in listOf(Key.DirectionUp, Key.DirectionDown)) {
            withField(Table) { field, state ->
                awaitText("два")
                field.performKeyInput { pressKey(Key.DirectionUp) }
                assertEquals(TextRange(first), state.selection)
                field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(key); keyUp(Key.ShiftLeft) }
                val target = if (key == Key.DirectionUp) TextRange(last, first) else TextRange(first, last)
                assertEquals(target, state.selection)
                assertTrue("| --- |" !in field.display())
            }
        }
    }

    @Test
    fun enterSendsTheFocusedTableOnce() {
        val sent = mutableListOf<String>()
        withField(Table, onSend = { sent.add(it) }) { field, state ->
            awaitText("два")
            field.performKeyInput { pressKey(Key.DirectionUp) }
            assertEquals(TextRange(Table.indexOf('|')), state.selection)
            field.performKeyInput { pressKey(Key.Enter) }
            assertEquals(listOf(Table), sent)
            assertEquals(Table, state.text.toString())
        }
    }

    @Test
    fun repairingTheSeparatorRestoresTheTable() {
        val broken = Table.replace("--- | ---", "--- | :")
        withField(broken) { field, state ->
            awaitText("Проверьте строку разделителей таблицы")
            val offset = broken.indexOf(':')
            state.edit { selection = TextRange(offset, offset + 1) }
            field.performTextInput("---")
            field.performKeyInput { pressKey(Key.Escape) }
            awaitText("два")
            assertEquals(Table, state.text.toString())
            assertTrue("| --- |" !in field.display())
            onNodeWithText("Проверьте строку разделителей таблицы", useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test
    fun invalidDiagramsKeepEditableSourceAndAnExplanation() {
        val opening = "```mermaid\n"
        for ((source, hint) in listOf(
            opening + "graph LR\nA-->B" to "Закройте блок Mermaid",
            opening + "\n```" to "Добавьте исходный текст Mermaid",
        )) {
            withField(source) { field, state ->
                state.edit { selection = TextRange.Zero }
                awaitText(hint)
                assertTrue("mermaid" in field.display())
                assertEquals(source, state.text.toString())
                state.edit {
                    replace(0, length, Diagram)
                    selection = TextRange(length)
                }
                awaitText("Mermaid")
                assertTrue("graph LR" !in field.display())
            }
        }
    }

    @Test
    fun diagramLengthIsMeasuredInUtf16AndOnlyOnTheBody() {
        val exact = "😀".repeat(16_384)
        assertTrue(!exact.exceedsDiagramLimit())
        assertTrue((exact + "x").exceedsDiagramLimit())
    }

    @Test
    fun f2AndEscapeEditOnlyTheFocusedTable() = withField(Table) { field, state ->
        awaitText("два")
        field.performKeyInput { pressKey(Key.DirectionUp); pressKey(Key.F2) }
        assertTrue("| --- |" in field.display())
        state.edit { selection = TextRange(Table.indexOf("два")) }
        field.performTextInput("ещё ")
        field.performKeyInput { pressKey(Key.Escape) }
        awaitText("ещё два")
        assertTrue("| --- |" !in field.display())
        assertEquals(Table.replace("два", "ещё два"), state.text.toString())
    }

    @Test
    fun emptyCellAfterEscapedPipeGetsTheInsertion() {
        val source = "До\n| A | B | C |\n| --- | --- | --- |\n| x\\|y |  | конец |\nПосле"
        withField(source) { field, state ->
            awaitText("конец")
            val middle = onNodeWithText("B", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
            val row = onNodeWithText("конец", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
            val origin = field.fetchSemanticsNode().boundsInRoot.topLeft
            field.performMouseInput { click(middle.copy(y = row.y) - origin) }
            assertTrue("| --- |" in field.display())
            field.performTextInput("X")
            field.performKeyInput { pressKey(Key.Escape) }
            awaitText("X")
            assertEquals(source.replace("|  |", "|  X|"), state.text.toString())
        }
    }

    @Test
    fun movingFromEditedTableToDiagramRestoresTheTable() {
        val source = "$Table\n\n$Diagram"
        withField(source) { field, state ->
            awaitText("Mermaid")
            awaitText("два")
            onNodeWithText("два", useUnmergedTree = true).performMouseInput { click(center) }
            field.performTextInput("ещё ")
            awaitText("Mermaid")
            onNodeWithText("Mermaid", useUnmergedTree = true).performMouseInput { advanceEventTime(700); click(center) }
            awaitText("ещё два")
            assertTrue("graph LR" in field.display(), "${state.selection}: ${field.display()}")
            assertTrue("| --- |" !in field.display())
            assertEquals(source.replace("два", "ещё два"), state.text.toString())
        }
    }

    @Test
    fun completionCannotRestoreADeletedDiagramButUndoCan() {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val cache = AuroraDiagramPreviews { _, _, _, _ ->
            started.complete(Unit)
            release.await()
            RenderedDiagram(ImageBitmap(140, 80), Size(140f, 80f), byteArrayOf())
        }
        withField(Diagram, cache) { field, state ->
            waitUntil(timeoutMillis = 3_000) { started.isCompleted }
            state.edit { selection = TextRange(0, length) }
            field.performTextInput("осталось")
            waitForIdle()
            release.complete(Unit)
            waitForIdle()
            assertEquals("осталось", field.display())
            onNodeWithText("Mermaid", useUnmergedTree = true).assertDoesNotExist()
            field.performKeyInput { keyDown(Key.CtrlLeft); pressKey(Key.Z); keyUp(Key.CtrlLeft) }
            assertEquals(Diagram, state.text.toString())
            state.edit { selection = TextRange(length) }
            awaitText("Mermaid")
        }
    }

    @Test
    fun replacingAValueInsideTheOpenTableDoesNotSelectTheBlock() = withField(Table) { field, state ->
        awaitText("два")
        onNodeWithText("два", useUnmergedTree = true).performMouseInput { click(center) }
        field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.DirectionRight); keyUp(Key.ShiftLeft) }
        assertEquals("д", state.text.substring(state.selection.min, state.selection.max))
        field.performTextInput("Д")
        field.performKeyInput { pressKey(Key.Escape) }
        awaitText("Два")
        assertEquals(Table.replace("два", "Два"), state.text.toString())
    }

    @Test
    fun copyAndSendTheSameMixedSourceExactlyOnce() {
        val source = "[сайт](https://example.org)\n- [x] задача\n\n$Table"
        val sent = mutableListOf<String>()
        var copied: String? = null
        withField(source, onCopy = { copied = it }, onSend = { sent.add(it) }) { field, _ ->
            awaitText("два")
            val modifier = if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft
            field.performKeyInput { keyDown(modifier); pressKey(Key.A); pressKey(Key.C); keyUp(modifier) }
            waitUntil(timeoutMillis = 3_000) { copied != null }
            field.performKeyInput { pressKey(Key.Enter) }
            assertEquals(source, copied)
            assertEquals(listOf(source), sent)
        }
    }

    @Test
    fun backwardDiagramDragCopiesBothFencesWithoutOpening() {
        var copied: String? = null
        withField(Diagram, onCopy = { copied = it }) { field, state ->
            awaitText("Mermaid")
            val layout = field.layout()
            val first = layout.getCursorRect(1).center
            val last = layout.getCursorRect(layout.layoutInput.text.text.indexOf("После") + 2).center
            field.performMouseInput { moveTo(last); press(); moveTo(first); release() }
            val range = TextRange(Diagram.indexOf("После") + 2, 1)
            assertEquals(range, state.selection)
            assertTrue("graph LR" !in field.display())
            field.performSemanticsAction(SemanticsActions.CopyText) { assertTrue(it()) }
            waitUntil(timeoutMillis = 3_000) { copied != null }
            assertEquals(Diagram.substring(range.min, range.max), copied)
        }
    }

    @Test
    fun thirdRowCellTargetsItsOwnSource() {
        val source = Table.replace("два |", "два |\n| Б | 24 |\n| В | 35 |")
        withField(source) { _, state ->
            awaitText("35")
            onNodeWithText("35", useUnmergedTree = true).performMouseInput { click(center) }
            assertEquals(TextRange(source.indexOf("35")), state.selection)
        }
    }

    @Test
    fun copyingFromAboveThroughTableExcludesItsFinalSeparator() {
        var copied: String? = null
        withField(Table, onCopy = { copied = it }) { field, state ->
            awaitText("два")
            state.edit { selection = TextRange.Zero }
            field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.DirectionDown); keyUp(Key.ShiftLeft) }
            field.performSemanticsAction(SemanticsActions.CopyText) { assertTrue(it()) }
            waitUntil(timeoutMillis = 3_000) { copied != null }
            assertEquals(Table.substringBeforeLast('\n'), copied)
        }
    }

    private fun withField(
        source: String,
        cache: AuroraDiagramPreviews? = null,
        onCopy: (String?) -> Unit = {},
        onSend: (String) -> Unit = {},
        verify: ComposeUiTest.(SemanticsNodeInteraction, TextFieldState) -> Unit,
    ) = runDesktopComposeUiTest(820, 600) {
        val state = TextFieldState(source, TextRange(source.length))
        val clipboard = object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = null

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                onCopy(clipEntry?.asAwtTransferable?.getTransferData(DataFlavor.stringFlavor) as? String)
            }
        }
        val diagrams = cache ?: AuroraDiagramPreviews { _, text, _, _ ->
            if ("invalid" in text) throw MermaidSyntaxException(2)
            RenderedDiagram(ImageBitmap(140, 80), Size(140f, 80f), byteArrayOf())
        }
        setContent {
            CompositionLocalProvider(LocalDiagramPreviews provides diagrams, LocalClipboard provides clipboard) {
                HbTheme {
                    AuroraMarkdownField(
                        state, { onSend(state.text.toString()) }, touch = false, canSend = true,
                        maxTextHeight = 510.dp, focused = true,
                        referenceDraftId = "blocks", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(600.dp),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        verify(field, state)
    }

    private fun ComposeUiTest.awaitText(text: String) {
        waitUntil(timeoutMillis = 3_000) {
            onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        waitForIdle()
    }

    private fun SemanticsNodeInteraction.display(): String = layout().layoutInput.text.text

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }

    private companion object {
        const val Table = "До\n| Имя | Дата |\n| --- | --- |\n| раз | два |\nПосле"
        const val Diagram = "До\n```mermaid\ngraph LR\nA-->B\n```\nПосле"
    }
}
