package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerWordNavigationTest {

    @Test
    fun commandMovesOneWordAtATime() = verifyWordMovement(Key.MetaLeft)

    @Test
    fun controlMovesOneWordAtATime() = verifyWordMovement(Key.CtrlLeft)

    private fun verifyWordMovement(modifier: Key) = withField("Первое второе третье") { field, state ->
        val second = state.text.indexOf("второе")
        val third = state.text.indexOf("третье")
        field.word(Key.DirectionLeft, modifier)
        assertEquals(TextRange(third), state.selection)
        field.word(Key.DirectionLeft, modifier)
        assertEquals(TextRange(second), state.selection)
        field.word(Key.DirectionRight, modifier)
        assertEquals(TextRange(second + "второе".length), state.selection)
        field.word(Key.DirectionRight, modifier)
        assertEquals(TextRange(state.text.length), state.selection)
        field.performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(TextRange(state.text.length - 1), state.selection)
    }

    @Test
    fun skipsPunctuationAndCrlfBetweenWords() = withField("Раз,  «два»!\r\nТри.") { field, state ->
        field.word(Key.DirectionLeft)
        assertEquals(TextRange(state.text.indexOf("Три")), state.selection)
        field.word(Key.DirectionLeft)
        assertEquals(TextRange(state.text.indexOf("два")), state.selection)
        field.word(Key.DirectionLeft)
        assertEquals(TextRange.Zero, state.selection)
        field.word(Key.DirectionRight)
        field.word(Key.DirectionRight)
        assertEquals(TextRange(state.text.indexOf("»")), state.selection)
    }

    @Test
    fun shiftLeftIncludesBothBoldMarkersWhenExtendingPastTheWord() =
        withField("До **слова** после") { field, state ->
            val anchor = state.text.length
            field.word(Key.DirectionLeft, extend = true)
            assertEquals(TextRange(anchor, state.text.indexOf("после")), state.selection)
            field.word(Key.DirectionLeft, extend = true)
            assertEquals(TextRange(anchor, state.text.indexOf("**")), state.selection)
            field.performTextInput("замены")
            assertEquals("До замены", state.text.toString())
        }

    @Test
    fun shiftRightIncludesTheHiddenAddressOfTheSelectedLink() =
        withField("До [слова](https://example.org) после", start = 0) { field, state ->
            field.word(Key.DirectionRight, Key.CtrlLeft, extend = true)
            field.word(Key.DirectionRight, Key.CtrlLeft, extend = true)
            assertEquals(TextRange(0, state.text.indexOf(" после")), state.selection)
            field.performTextInput("Сразу")
            assertEquals("Сразу после", state.text.toString())
        }

    @Test
    fun replacingOnlyTheWordPreservesBoldMarkers() = withField("До **слова** после", start = 0) { field, state ->
        val start = state.text.indexOf("слова")
        val end = start + "слова".length
        field.word(Key.DirectionRight)
        field.word(Key.DirectionRight)
        assertEquals(TextRange(end), state.selection)
        field.word(Key.DirectionLeft, extend = true)
        assertEquals(TextRange(end, start), state.selection)
        field.performTextInput("правки")
        assertEquals("До **правки** после", state.text.toString())
    }

    @Test
    fun skipsBackticksWhenLeavingInlineCode() = withField("До `два слова` после") { field, state ->
        for (word in listOf("после", "слова", "два", "До")) {
            field.word(Key.DirectionLeft)
            assertEquals(TextRange(state.text.indexOf(word)), state.selection)
        }
    }

    @Test
    fun shiftLeftFromAfterTheVisibleClosingMarkerIncludesTheOpeningMarker() = withField("До **слова**") {
        field, state ->
        field.word(Key.DirectionLeft, extend = true)
        assertEquals(TextRange(state.text.length, state.text.indexOf("**")), state.selection)
        field.performTextInput("замены")
        assertEquals("До замены", state.text.toString())
    }

    @Test
    fun wordMovementReturnsToCaretAfterScrollingTheDraftAway() =
        withField("Строка с текстом\n".repeat(100) + "Последнее слово") { field, state ->
            repeat(12) { field.performMouseInput { moveTo(center); scroll(-10f) } }
            val layouts = mutableListOf<TextLayoutResult>()
            field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
            assertTrue("Последнее" !in layouts.single().layoutInput.text.text)
            assertEquals(TextRange(state.text.length), state.selection)
            field.word(Key.DirectionLeft)
            assertEquals(TextRange(state.text.lastIndexOf("слово")), state.selection)
        }

    @Test
    fun deletesOnlyTheLeftPartOfTheWord() = withField("раз дватри", start = "раз два".length) { field, state ->
        field.word(Key.DirectionLeft, Key.CtrlLeft, extend = true)
        assertEquals(TextRange("раз два".length, "раз ".length), state.selection)
        state.edit { selection = TextRange("раз два".length) }
        field.word(Key.Backspace, Key.CtrlLeft)
        assertEquals("раз три", state.text.toString())
        assertEquals(TextRange("раз ".length), state.selection)
    }

    @Test
    fun includesTrailingPunctuationAndSpaces() = withField("раз два!  ") { field, state ->
        field.word(Key.DirectionLeft, extend = true)
        assertEquals(TextRange(state.text.length, "раз ".length), state.selection)
        state.edit { selection = TextRange(length) }
        field.word(Key.Backspace)
        assertEquals("раз ", state.text.toString())
        assertEquals(TextRange("раз ".length), state.selection)
    }

    @Test
    fun deletesOnlyAnExistingBackwardsSelection() = withField("один второй три") { field, state ->
        val start = state.text.indexOf("ор")
        state.edit { selection = TextRange(start + 2, start) }
        field.word(Key.Backspace)
        assertEquals("один втой три", state.text.toString())
        assertEquals(TextRange(start), state.selection)
    }

    @Test
    fun selectsAndDeletesOneHardLineBreak() = verifyLineBreak("\n")

    @Test
    fun selectsAndDeletesOneCrlf() = verifyLineBreak("\r\n")

    private fun verifyLineBreak(separator: String) {
        val lineStart = "один".length + separator.length
        withField("один${separator}два", lineStart) { field, state ->
            field.word(Key.DirectionLeft, extend = true)
            assertEquals(TextRange(lineStart, "один".length), state.selection)
            state.edit { selection = TextRange(lineStart) }
            field.word(Key.Backspace)
            assertEquals("одиндва", state.text.toString())
            assertEquals(TextRange("один".length), state.selection)
        }
    }

    @Test
    fun selectsTheLanguageFenceBreakAndWordInBothDirections() {
        val source = "Строка выше\n```kotlin\nval a = 1\n```"
        val opening = source.indexOf("```")
        val language = source.indexOf("kotlin")
        val end = language + "kotlin".length
        val previous = source.indexOf("выше")
        withField(source, end) { field, state ->
            for (offset in listOf(language, opening, opening - 1, previous)) {
                field.word(Key.DirectionLeft, extend = true)
                assertEquals(TextRange(end, offset), state.selection)
            }
            state.edit { selection = TextRange(previous) }
            for (offset in listOf(opening - 1, opening, language, end)) {
                field.word(Key.DirectionRight, extend = true)
                assertEquals(TextRange(previous, offset), state.selection)
            }
        }
    }

    @Test
    fun deletesOnlyTheOpeningTicksBeforeTheLanguage() {
        val source = "Текст\n```kotlin\nval x = 1\n```"
        withField(source, source.indexOf("kotlin")) { field, state ->
            field.word(Key.Backspace)
            assertEquals("Текст\nkotlin\nval x = 1\n```", state.text.toString())
            assertEquals(TextRange("Текст\n".length), state.selection)
        }
    }

    @Test
    fun deletesLanguageThenTicksAndKeepsThePreviousLine() = withField("Текст\n```kotlin") { field, state ->
        field.word(Key.Backspace, Key.CtrlLeft)
        assertEquals("Текст\n```", state.text.toString())
        field.word(Key.Backspace, Key.CtrlLeft)
        assertEquals("Текст\n", state.text.toString())
    }

    @Test
    fun protectsBreaksAroundFences() = withField("До\n```kt\nval x = 1\n```\nПосле") { field, state ->
        val source = state.text.toString()
        val stops = listOf(
            source.indexOf("```"), source.indexOf("val"), source.lastIndexOf("```"), source.indexOf("После"),
        )
        for (offset in stops) {
            state.edit { selection = TextRange(offset) }
            field.word(Key.Backspace)
            assertEquals(source, state.text.toString())
            assertEquals(TextRange(offset), state.selection)
        }
    }

    @Test
    fun plainWordArrowsStopAtBothFencesWithAndWithoutLanguage() {
        for (language in listOf("", "kotlin")) {
            val source = "## До\n```$language\nкод\n```\nПосле"
            val opening = source.indexOf("```")
            val closing = source.lastIndexOf("```")
            val stops = listOf(
                opening - 1, opening, opening + 3, opening + 3 + language.length, source.indexOf("код"),
                closing - 1, closing, closing + 3, closing + 4,
            ).distinct()
            withField(source, stops.first()) { field, state ->
                for (offset in stops.drop(1)) {
                    field.word(Key.DirectionRight)
                    assertEquals(TextRange(offset), state.selection, "Right, $language")
                }
                for (offset in stops.asReversed().drop(1)) {
                    field.word(Key.DirectionLeft)
                    assertEquals(TextRange(offset), state.selection, "Left, $language")
                }
                assertEquals(source, state.text.toString())
            }
        }
    }

    @Test
    fun extendingAcrossTheBlockStillSelectsTheLanguageBeforeTheTicks() {
        val source = "До\n```kotlin\nкод\n```"
        val opening = source.indexOf("```")
        val closing = source.lastIndexOf("```")
        val body = source.indexOf("код")
        val stops = listOf(opening, opening + 3, body - 1, body, closing - 1, closing, source.length)
        withField(source) { field, state ->
            for (offset in stops.asReversed().drop(1)) {
                field.word(Key.DirectionLeft, extend = true)
                assertEquals(TextRange(source.length, offset), state.selection)
            }
            state.edit { selection = TextRange(opening) }
            for (offset in stops.drop(1)) {
                field.word(Key.DirectionRight, extend = true)
                assertEquals(TextRange(opening, offset), state.selection)
            }
        }
    }

    @Test
    fun deletingTheLastWordAfterReturningToAHeadingLeavesItsPrefix() {
        val source = "## Заголовок\n```kt\nкод\n```"
        withField(source, source.indexOf("```")) { field, state ->
            field.word(Key.DirectionLeft)
            assertEquals(TextRange(source.indexOf('\n')), state.selection)
            field.word(Key.Backspace)
            assertEquals(source.replace("Заголовок", ""), state.text.toString())
        }
    }

    @Test
    fun openingAndClosingEdgesOnlyDeleteAvailableCharacters() = withField("```kt\nval n = 1\n```") { field, state ->
        val source = state.text.toString()
        state.edit { selection = TextRange.Zero }
        field.word(Key.Backspace, Key.CtrlLeft)
        assertEquals(source, state.text.toString())
        state.edit { selection = TextRange(length) }
        field.word(Key.Backspace, Key.CtrlLeft)
        assertEquals(source.dropLast(3), state.text.toString())
        state.edit { selection = TextRange(3) }
        field.performKeyInput { pressKey(Key.Backspace) }
        assertEquals(source.dropLast(3).drop(1), state.text.toString())
    }

    @Test
    fun replacingTheSelectedLinkLabelKeepsTheUrl() {
        val source = "До [слово](https://example.org) после"
        withField(source, source.indexOf("]")) { field, state ->
            field.word(Key.DirectionLeft, extend = true)
            assertEquals(TextRange(source.indexOf("]"), source.indexOf("слово")), state.selection)
            field.performTextInput("замена")
            assertEquals(source.replace("слово", "замена"), state.text.toString())
        }
    }

    @Test
    fun readOnlyDraftIgnoresWordDeletion() = withField("До правки", readOnly = true) { field, state ->
        field.word(Key.Backspace)
        assertEquals("До правки", state.text.toString())
    }

    @Test
    fun treatsIdentifiersAsWordsAndEachDottedSegmentSeparately() {
        val source = "```kt\nval user_id = getUserName + kotlin.math.PI\n```"
        val end = source.indexOf("\n```")
        withField(source, end) { field, state ->
            for (word in listOf("PI", "math", "kotlin", "getUserName", "user_id")) {
                field.word(Key.DirectionLeft, Key.CtrlLeft)
                assertEquals(TextRange(source.indexOf(word)), state.selection)
            }
            state.edit { selection = TextRange(end) }
            for (word in listOf("PI", "math", "kotlin", "getUserName", "user_id")) {
                field.word(Key.Backspace)
                assertEquals(source.take(source.indexOf(word)) + "\n```", state.text.toString())
            }
        }
    }

    @Test
    fun separatesClosingBraceFromIndentation() = withField("```kt\n    }") { field, state ->
        field.word(Key.Backspace)
        assertEquals("```kt\n    ", state.text.toString())
        field.word(Key.Backspace)
        assertEquals("```kt\n", state.text.toString())
    }

    @Test
    fun deletingFormattedWordsFromInsideKeepsTheMarkers() {
        for (source in listOf("До **слово**", "До `слово`", "До [слово](https://example.org)")) {
            withField(source, source.indexOf("слово") + "слово".length) { field, state ->
                field.word(Key.Backspace)
                assertEquals(source.replace("слово", ""), state.text.toString())
                field.performTextInput("правки")
                assertEquals(source.replace("слово", "правки"), state.text.toString())
            }
        }
    }

    @Test
    fun deletingFormattedWordsFromOutsideRemovesBothMarkers() {
        for (source in listOf("До **слово**", "До `слово`")) {
            withField(source) { field, state ->
                field.word(Key.Backspace)
                assertEquals("До ", state.text.toString())
                assertEquals(TextRange("До ".length), state.selection)
            }
        }
    }

    @Test
    fun wordDeletionCrossesSoftWraps() {
        val word = "длинное".repeat(25)
        withField("До $word") { field, state ->
            val layouts = mutableListOf<TextLayoutResult>()
            field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
            assertTrue(layouts.single().lineCount > 1)
            field.word(Key.Backspace)
            assertEquals("До ", state.text.toString())
        }
    }

    @Test
    fun referenceFieldDeletesJustOneWord() = runDesktopComposeUiTest(800, 360) {
        val source = "раз два!  "
        val value = mutableStateOf(TextFieldValue(source, TextRange(source.length)))
        setContent {
            HbTheme {
                AuroraComposerField(
                    value.value, { value.value = it }, {}, touch = false, canSend = true, maxTextHeight = 300.dp,
                    focused = true, referenceDraftId = "chat", referenceProjectId = null, references = null,
                    onAction = {}, onLineBreak = {}, modifier = Modifier.width(620.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        field.word(Key.Backspace)
        assertEquals("раз ", value.value.text)
        assertEquals(TextRange("раз ".length), value.value.selection)
        value.value = TextFieldValue("раз два три", TextRange("раз".length))
        field.word(Key.Delete)
        assertEquals("раз три", value.value.text)
        assertEquals(TextRange("раз".length), value.value.selection)
    }

    @Test
    fun deleteRemovesTheRemainingPartOfTheWord() {
        for (modifier in listOf(Key.CtrlLeft, Key.MetaLeft)) {
            val start = "раз дв".length
            withField("раз дватри ещё", start) { field, state ->
                field.word(Key.Delete, modifier)
                assertEquals("раз дв ещё", state.text.toString())
                assertEquals(TextRange(start), state.selection)
            }
        }
    }

    @Test
    fun numpadDeleteIncludesInterveningPunctuationAndWhitespace() = withField("раз,  два три", "раз".length) {
        field, state ->
        field.word(Key.NumPadDelete, Key.CtrlLeft)
        assertEquals("раз три", state.text.toString())
        assertEquals(TextRange("раз".length), state.selection)
    }

    @Test
    fun deleteOnlyRemovesTheSelectedTextAndDoesNothingAtTheEnd() = withField("раз два три") { field, state ->
        val start = state.text.indexOf("два")
        field.word(Key.Delete)
        assertEquals("раз два три", state.text.toString())
        state.edit { selection = TextRange(start + 2, start) }
        field.word(Key.Delete)
        assertEquals("раз а три", state.text.toString())
        assertEquals(TextRange(start), state.selection)
    }

    @Test
    fun deleteOnlyJoinsOneOrdinaryLine() {
        for (separator in listOf("\n", "\r\n")) {
            withField("раз${separator}два три", "раз".length) { field, state ->
                field.word(Key.Delete)
                assertEquals("раздва три", state.text.toString())
                assertEquals(TextRange("раз".length), state.selection)
            }
        }
    }

    @Test
    fun deleteProtectsAllFourFenceBreaks() = withField("До\n```kt\nval x = 1\n```\nПосле") { field, state ->
        val source = state.text.toString()
        for (offset in source.indices.filter { source[it] == '\n' }) {
            state.edit { selection = TextRange(offset) }
            field.word(Key.Delete, Key.CtrlLeft)
            assertEquals(source, state.text.toString())
            assertEquals(TextRange(offset), state.selection)
        }
    }

    @Test
    fun deleteRemovesOnlyAnOpeningFenceOrItsLanguage() {
        val source = "До\n```kotlin\nval n = 1\n```"
        withField(source, source.indexOf("```")) { field, state ->
            field.word(Key.Delete)
            assertEquals(source.replaceFirst("```", ""), state.text.toString())
        }
        withField(source, source.indexOf("kotlin")) { field, state ->
            field.word(Key.Delete)
            assertEquals(source.replace("kotlin", ""), state.text.toString())
        }
    }

    @Test
    fun deleteInsideAndOutsideInlineFormatting() {
        for (span in listOf("**слово**", "`слово`", "[слово](https://example.org)")) {
            val source = "До $span после"
            withField(source, source.indexOf("слово")) { field, state ->
                field.word(Key.Delete)
                assertEquals(source.replace("слово", ""), state.text.toString())
                field.performTextInput("правки")
                assertEquals(source.replace("слово", "правки"), state.text.toString())
            }
            withField(source, source.indexOf(span)) { field, state ->
                field.word(Key.Delete)
                assertEquals("До  после", state.text.toString())
            }
        }
    }

    @Test
    fun deleteTraversesIndividualPartsOfQualifiedNames() {
        val source = "```kt\nuser_id.kotlin.math.PI\n```"
        withField(source, source.indexOf("user_id")) { field, state ->
            for (tail in listOf(".kotlin.math.PI", ".math.PI", ".PI", "")) {
                field.word(Key.Delete, Key.CtrlLeft)
                assertEquals("```kt\n$tail\n```", state.text.toString())
            }
        }
    }

    @Test
    fun shiftRightFromEndOfLineExtendsTheExistingSelectionToTheNextWord() {
        for (modifier in listOf(Key.CtrlLeft, Key.MetaLeft)) {
            withField("Раз\nдва три", start = 0) { field, state ->
                field.word(Key.DirectionRight, modifier, extend = true)
                assertEquals(TextRange(0, "Раз".length), state.selection)
                field.word(Key.DirectionRight, modifier, extend = true)
                assertEquals(TextRange(0, "Раз\nдва".length), state.selection)
                field.word(Key.DirectionLeft, modifier, extend = true)
                assertEquals(TextRange(0, "Раз\n".length), state.selection)
                field.word(Key.DirectionLeft, modifier, extend = true)
                assertEquals(TextRange(0, "Раз".length), state.selection)
            }
        }
    }

    @Test
    fun shiftRightSkipsBlankLinesAndIndentationBeforeTheFirstWord() {
        val source = "Раз\r\n  \r\n\t  два ещё"
        val start = source.indexOf('\r')
        withField(source, start) { field, state ->
            field.word(Key.DirectionRight, extend = true)
            assertEquals(TextRange(start, source.indexOf(" ещё")), state.selection)
            field.performTextInput("!")
            assertEquals("Раз! ещё", state.text.toString())
        }
    }

    @Test
    fun shiftRightAlsoCrossesTrailingSpacesBeforeTheBreak() {
        val source = "Раз  \t\n  два ещё"
        withField(source, start = 0) { field, state ->
            field.word(Key.DirectionRight, extend = true)
            field.word(Key.DirectionRight, extend = true)
            assertEquals(TextRange(0, source.indexOf(" ещё")), state.selection)
        }
    }

    @Test
    fun shiftRightAcrossEmptyCodeLinesStopsAfterFirstIdentifier() {
        val source = "```kotlin\nimport app.Test\n\n    class Model\n```"
        val start = source.indexOf("import")
        withField(source, start) { field, state ->
            state.edit { selection = TextRange(start, source.indexOf("\n\n")) }
            field.word(Key.DirectionRight, extend = true)
            assertEquals(TextRange(start, source.indexOf(" Model")), state.selection)
        }
    }

    @Test
    fun shiftRightDoesNotSkipAnOpeningFenceAfterAnEmptyLine() {
        val source = "Раз\n\n```kt\nval n = 1\n```"
        val start = source.indexOf('\n')
        val opening = source.indexOf("```")
        withField(source, start) { field, state ->
            field.word(Key.DirectionRight, extend = true)
            assertEquals(TextRange(start, opening), state.selection)
            field.word(Key.DirectionRight, extend = true)
            assertEquals(TextRange(start, opening + 3), state.selection)
        }
    }

    @Test
    fun shiftRightPastNewlineIncludesBothBoldMarkersAndShrinksBackBeforeTheWord() {
        val source = "Раз\n**два** три"
        val start = source.indexOf('\n')
        withField(source, start) { field, state ->
            field.word(Key.DirectionRight, extend = true)
            assertEquals(TextRange(start, source.indexOf(" три")), state.selection)
            field.word(Key.DirectionLeft, extend = true)
            assertEquals(TextRange(start, source.indexOf("**")), state.selection)
            field.word(Key.DirectionLeft, extend = true)
            assertEquals(TextRange(start), state.selection)
        }
    }

    @Test
    fun reversingOverTheBreakStopsAtTheAnchorBeforeExpandingAgain() {
        val source = "Раз\nдва три"
        val anchor = source.indexOf("два")
        withField(source, anchor) { field, state ->
            field.word(Key.DirectionLeft, extend = true)
            assertEquals(TextRange(anchor, anchor - 1), state.selection)
            field.word(Key.DirectionRight, extend = true)
            assertEquals(TextRange(anchor), state.selection)
            field.word(Key.DirectionRight, extend = true)
            assertEquals(TextRange(anchor, source.indexOf(" три")), state.selection)
        }
    }

    private fun SemanticsNodeInteraction.word(direction: Key, modifier: Key = Key.MetaLeft, extend: Boolean = false) {
        performKeyInput {
            keyDown(modifier)
            if (extend) keyDown(Key.ShiftLeft)
            pressKey(direction)
            if (extend) keyUp(Key.ShiftLeft)
            keyUp(modifier)
        }
    }

    private fun withField(
        source: String,
        start: Int = source.length,
        readOnly: Boolean = false,
        verify: (SemanticsNodeInteraction, TextFieldState) -> Unit,
    ) = runDesktopComposeUiTest(800, 360) {
        val state = TextFieldState(source, TextRange(start))
        setContent {
            HbTheme {
                AuroraMarkdownField(
                    state, {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                    referenceDraftId = "chat", referenceProjectId = null, references = null, onAction = {},
                    modifier = Modifier.width(620.dp), readOnly = readOnly,
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        verify(field, state)
    }
}
