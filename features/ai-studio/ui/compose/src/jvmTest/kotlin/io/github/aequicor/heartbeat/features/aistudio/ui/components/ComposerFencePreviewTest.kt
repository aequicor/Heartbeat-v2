package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerFencePreviewTest {

    @Test
    fun shellTypingAndDeletionRevealOneDelimiterAtATime() = runDesktopComposeUiTest(900, 480) {
        val state = TextFieldState("BEFORE\n", TextRange(7))
        setContent {
            HbTheme {
                AuroraMarkdownField(
                    state, onSend = {}, touch = false, canSend = true, maxTextHeight = 420.dp, focused = true,
                    referenceDraftId = "probe", referenceProjectId = null, references = null, onAction = {},
                    modifier = Modifier.width(620.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        fun visibleText(): String = field.layout().replace(EmSpace, "")
        repeat(3) { index ->
            field.performTextInput(Grave)
            assertEquals("BEFORE\n" + Grave.repeat(index + 1), visibleText())
        }
        field.typeLineBreak()
        field.performTextInput("BODY")
        field.typeLineBreak()
        repeat(3) { index ->
            field.performTextInput(Grave)
            assertEquals("BEFORE\n$Fence\nBODY\n" + Grave.repeat(index + 1), visibleText())
        }
        val closed = state.text.toString()
        val closeBoundary = state.selection.end
        field.performTextInput(" ")
        assertEquals("BEFORE\nКод\nBODY ", visibleText())
        field.performKeyInput { pressKey(Key.Backspace) }
        assertEquals(closed, state.text.toString())
        assertEquals(closed, visibleText())
        field.performTextInput(" ")
        field.performTextInput("AFTER")
        assertEquals("$closed \nAFTER", state.text.toString())
        assertTrue(visibleText().endsWith("AFTER"))
        repeat(5) { field.performKeyInput { pressKey(Key.Backspace) } }
        assertTrue(visibleText().contains("BODY"))
        runOnIdle { state.edit { selection = TextRange(closeBoundary) } }
        assertTrue(visibleText().contains(Fence))
        field.performKeyInput { pressKey(Key.Backspace) }
        assertTrue(visibleText().contains("\n$Grave$Grave"))
        assertTrue(state.text.startsWith("BEFORE\n$Fence\nBODY\n$Grave$Grave"))
        val withoutClosingTick = state.text.toString()
        field.performTextInput(Grave)
        field.performKeyInput { pressKey(Key.DirectionLeft); pressKey(Key.Delete) }
        assertEquals(withoutClosingTick, state.text.toString())
    }

    @Test
    fun typedClosingDelimiterKeepsRawSourceAndNeighborsInPlace() = runDesktopComposeUiTest(900, 480) {
        val source = "ALPHA BEFORE\n${Fence}kotlin\nval body = 1\n$Grave$Grave"
        val state = TextFieldState(source, TextRange(source.length))
        setContent {
            HbTheme {
                Box(Modifier.fillMaxSize()) {
                    AuroraMarkdownField(
                        state, onSend = {}, touch = false, canSend = true, maxTextHeight = 420.dp, focused = true,
                        referenceDraftId = "probe", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(620.dp).align(Alignment.BottomStart),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        fun boxes() = listOf("ALPHA BEFORE", "val body").map { needle ->
            val layout = field.textLayout()
            val offset = layout.layoutInput.text.text.indexOf(needle)
            layout.getBoundingBox(offset).translate(field.fetchSemanticsNode().boundsInRoot.topLeft)
        }
        val before = boxes()
        field.performTextInput(Grave)
        val closed = boxes()
        assertEquals(before, closed)
        assertEquals(source + Grave, field.layout())
        field.performKeyInput { pressKey(Key.Backspace) }
        assertEquals(before, boxes())
        assertEquals(source, field.layout())
    }

    @Test
    fun switchingToPreviewRemovesExactlyTheStructuralLineForCrlf() = verifyPreviewLineGrid(
        "ALPHA BEFORE\r\n${Fence}kotlin\r\nval first = 1\r\nval second = 2\r\n$Fence \r\nOMEGA AFTER",
        removesClosingLine = true,
    )

    @Test
    fun switchingToPreviewKeepsTheLineGridForCodeOnTheOpeningLine() = verifyPreviewLineGrid(
        "ALPHA BEFORE\n${Fence}val first = 1\n$Fence \nOMEGA AFTER",
        removesClosingLine = false,
    )

    private fun verifyPreviewLineGrid(source: String, removesClosingLine: Boolean) = runDesktopComposeUiTest(960, 600) {
        val caret = source.lastIndexOf(Grave) + 1
        val state = TextFieldState(source, TextRange(caret))
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(fontFamily = HbAuroraFont()) {
                    Box(Modifier.fillMaxSize()) {
                        AuroraMarkdownField(
                            state, onSend = {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                            referenceDraftId = "probe", referenceProjectId = null, references = null, onAction = {},
                            modifier = Modifier.width(410.dp).align(Alignment.BottomStart),
                        )
                    }
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        val sourceGrid = field.lineGrid()
        val closingLine = field.textLayout().getLineForOffset(caret - 1)
        val closingHeight = sourceGrid[closingLine] - sourceGrid[closingLine - 1]
        val expectedGrid = if (removesClosingLine) {
            sourceGrid.mapIndexedNotNull { index, y ->
                when {
                    index == closingLine -> null
                    index < closingLine -> y + closingHeight
                    else -> y
                }
            }
        } else sourceGrid
        field.performKeyInput { pressKey(Key.DirectionRight) }
        assertTrue(Fence !in field.layout())
        assertEquals(expectedGrid, field.lineGrid())
        field.performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(source, field.layout())
        assertEquals(sourceGrid, field.lineGrid())
    }

    @Test
    fun previewSurfaceEndsOnTheLastCodeLineAtEof() = verifyCodeSurface(blankInside = false, blankAfter = false)

    @Test
    fun previewSurfaceCoversAnExplicitEmptyCodeLineAtEof() = verifyCodeSurface(blankInside = true, blankAfter = false)

    @Test
    fun previewSurfaceStopsBeforeTheEmptyLineFollowingTheBlock() = verifyCodeSurface(
        blankInside = false, blankAfter = true,
    )

    @Test
    fun previewSurfaceDistinguishesEmptyLinesInsideAndAfterTheBlock() = verifyCodeSurface(
        blankInside = true, blankAfter = true,
    )

    private fun verifyCodeSurface(blankInside: Boolean, blankAfter: Boolean) = runDesktopComposeUiTest(960, 600) {
        val prefix = "BEFORE\n"
        val state = TextFieldState(prefix, TextRange(prefix.length))
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(fontFamily = HbAuroraFont()) {
                    AuroraMarkdownField(
                        state, onSend = {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                        referenceDraftId = "probe", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(410.dp),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        field.performTextInput(Fence)
        field.typeLineBreak()
        field.performTextInput("fdfd")
        field.typeLineBreak()
        if (blankInside) field.typeLineBreak()
        field.performTextInput(Fence)
        if (blankAfter) {
            field.typeLineBreak()
            field.typeLineBreak()
            field.performTextInput("AFTER")
        }

        val source = state.text.toString()
        val inside = if (blankInside) "\n" else ""
        val after = if (blankAfter) "\n\nAFTER" else ""
        assertEquals("$prefix$Fence\nfdfd\n$inside$Fence$after", source)
        runOnIdle { state.edit { selection = TextRange(0) } }
        val layout = field.textLayout()
        assertEquals("${prefix}Код\nfdfd$inside$after", layout.layoutInput.text.text.replace(EmSpace, ""))
        val bodyLine = layout.getLineForOffset(layout.layoutInput.text.text.indexOf("fdfd"))
        val surfaceStart = layout.getLineTop(bodyLine - 1).roundToInt()
        val lastCodeLine = bodyLine + if (blankInside) 1 else 0
        val surfaceEnd = layout.getLineBottom(lastCodeLine).roundToInt()
        val pixels = field.captureToImage().toPixelMap()
        val color = HbAuroraColors.WorkHover.toArgb()
        val filledRows = (0 until pixels.height).filter { pixels[pixels.width / 2, it].toArgb() == color }
        assertEquals((surfaceStart until surfaceEnd).toList(), filledRows)
    }

    @Test
    fun movingBackFromTheFollowingParagraphRevealsTheClosingFence() = verifyClosingFenceNavigation("\n")

    @Test
    fun movingBackFromTheFollowingCrlfParagraphRevealsTheClosingFence() = verifyClosingFenceNavigation("\r\n")

    @Test
    fun backspaceAfterReturningFromTheFollowingParagraphDeletesOneTrailingSpaceFirst() =
        verifyClosingFenceNavigation("\n", trailingSpace = " ")

    private fun verifyClosingFenceNavigation(lineBreak: String, trailingSpace: String = "") = runDesktopComposeUiTest(
        900, 480,
    ) {
        val source = listOf("BEFORE", Fence, "fdfd", Fence + trailingSpace, "AFTER").joinToString(lineBreak)
        val after = source.indexOf("AFTER")
        val closeEnd = source.lastIndexOf(Grave) + 1
        val state = TextFieldState(source, TextRange(after))
        setContent {
            HbTheme {
                AuroraMarkdownField(
                    state, onSend = {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                    referenceDraftId = "probe", referenceProjectId = null, references = null, onAction = {},
                    modifier = Modifier.width(620.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        val preview = listOf("BEFORE", "Код", "fdfd$trailingSpace", "AFTER").joinToString(lineBreak)
        assertEquals(preview, field.layout().replace(EmSpace, ""))
        field.performKeyInput { pressKey(Key.Backspace) }
        assertEquals(source, state.text.toString())
        assertEquals(TextRange(after), state.selection)
        field.performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(TextRange(after - lineBreak.length), state.selection)
        val sourceWithoutSpace = source.removeRange(closeEnd, closeEnd + trailingSpace.length)
        if (trailingSpace.isNotEmpty()) {
            field.performKeyInput { pressKey(Key.Backspace) }
            assertEquals(sourceWithoutSpace, state.text.toString())
            assertEquals(TextRange(closeEnd), state.selection)
        }
        assertEquals(sourceWithoutSpace, field.layout())
        field.performKeyInput { pressKey(Key.Backspace) }
        assertEquals(sourceWithoutSpace.removeRange(closeEnd - 1, closeEnd), state.text.toString())
    }

    @Test
    fun openingLineTextDoesNotDisappearWhenTheCaretLeavesAClosedFence() {
        val info = "первое слово со пробелами"
        val source = "BEFORE\n$Fence$info\n$Fence\nAFTER"
        val decorations = parseReplyMarkdown(source).markdownDecorations(source)
        val projection = ComposerDraftProjection(source, TextRange(0, source.length), decorations, null) { null }
        val outside = TextRange(source.length)
        val code = projection.displayText(outside)
        assertTrue(info in code, "Opening text disappeared: ${code.escape()}")
        assertEquals("BEFORE\nКод\n$info\nAFTER", code.replace(EmSpace, ""))
        val letter = code.indexOf(info) + 4
        assertEquals(source.indexOf(info) + 4, projection.sourceOffset(letter, outside))
        assertEquals(source, projection.displayText(TextRange(source.indexOf(Fence))).replace(EmSpace, ""))
    }

    @Test
    fun inlineTriplesRestoreOneTickAtATimeAndKeepNeighbors() = runDesktopComposeUiTest(900, 480) {
        val inline = "${Fence}код$Fence"
        val draft = "BEFORE $inline"
        val state = TextFieldState(draft, TextRange(draft.length))
        setContent {
            HbTheme {
                AuroraMarkdownField(
                    state, onSend = {}, touch = false, canSend = true, maxTextHeight = 420.dp, focused = true,
                    referenceDraftId = "probe", referenceProjectId = null, references = null, onAction = {},
                    modifier = Modifier.width(620.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        assertEquals(draft, field.layout())
        field.performTextInput(" AFTER")
        assertEquals("BEFORE код AFTER", field.layout())
        repeat(" AFTER".length) {
            field.performKeyInput { pressKey(Key.Backspace) }
            assertTrue(field.layout().startsWith("BEFORE "))
            assertTrue(field.layout().contains("код"))
        }
        assertEquals(draft, state.text.toString())
        assertEquals(draft, field.layout())
        field.performKeyInput { pressKey(Key.Backspace) }
        assertEquals(draft.dropLast(1), state.text.toString())
        assertEquals(draft.dropLast(1), field.layout())
    }

    @Test
    fun directProjectionForRawAndClosedDocument() {
        val decorate = ComposerMarkdownDecorations { document, source -> document.markdownDecorations(source) }
        val unopened = listOf(
            Fence,
            "BEFORE\n$Fence",
            "BEFORE\n${Fence}kotlin\nBODY",
            "BEFORE\n$Fence\nBODY\n$Grave$Grave\nAFTER",
        )
        for (source in unopened) {
            val projection = ComposerDraftProjection(
                source, TextRange(0, source.length), decorate.forSource(source), null,
            ) { null }
            for (offset in listOf(0, source.length)) {
                assertEquals(source, projection.displayText(TextRange(offset)))
                assertTrue(projection.displayCodeSurfaces(TextRange(offset)).isEmpty())
            }
        }

        val closed = mapOf(
            "BEFORE\n${Fence}kotlin\nBODY\n$Fence\nAFTER" to "BEFORE\nkotlin\nBODY\nAFTER",
            "BEFORE\n$Fence\n$Fence\nAFTER" to "BEFORE\nКод\nAFTER",
            "BEFORE\r\n$Fence\r\nBODY\r\n$Fence\r\nAFTER" to
                "BEFORE\r\nКод\r\nBODY\r\nAFTER",
            "BEFORE\n$Fence\nBODY\n$Fence" to "BEFORE\nКод\nBODY",
            "BEFORE\n$Fence\nBODY\n$Fence\n" to "BEFORE\nКод\nBODY\n",
            "BEFORE\n$Fence\nBODY\n$Fence " to "BEFORE\nКод\nBODY ",
            "BEFORE\n$Fence\nBODY\n\n$Fence" to "BEFORE\nКод\nBODY\n",
            "BEFORE\n$Fence\nBODY\n\n$Fence\nAFTER" to "BEFORE\nКод\nBODY\n\nAFTER",
        )
        for ((source, visible) in closed) {
            val projection = ComposerDraftProjection(
                source, TextRange(0, source.length), decorate.forSource(source), null,
            ) { null }
            assertEquals(source, projection.displayText(TextRange(source.lastIndexOf(Grave) + 1)))
            assertEquals(visible, projection.displayText(TextRange(0)).replace(EmSpace, ""))
        }

        val inline = "${Fence}код$Fence"
        val source = "$inline AFTER"
        val projection = ComposerDraftProjection(
            source, TextRange(0, source.length), decorate.forSource(source), null,
        ) { null }
        assertEquals(source, projection.displayText(TextRange(inline.length)))
        assertEquals("код AFTER", projection.displayText(TextRange(source.length)))
        assertTrue(projection.displayCodeSurfaces(TextRange(source.length)).isEmpty())
    }

    private fun SemanticsNodeInteraction.layout(): String = textLayout().layoutInput.text.text

    private fun SemanticsNodeInteraction.typeLineBreak() = performKeyInput {
        keyDown(Key.ShiftLeft)
        pressKey(Key.Enter)
        keyUp(Key.ShiftLeft)
    }

    private fun SemanticsNodeInteraction.lineGrid(): List<Int> {
        val text = textLayout()
        val top = fetchSemanticsNode().boundsInRoot.top
        val baselines = (0 until text.lineCount).map { (text.getLineBaseline(it) + top).toInt() }
        return baselines + (text.getLineBottom(text.lineCount - 1) + top).toInt()
    }

    private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }

    private fun String.escape(): String = replace("\r", "^").replace("\n", "|")

    private companion object {
        const val Grave = "`"
        const val Fence = "```"
        const val EmSpace = "\u2003"
    }
}
