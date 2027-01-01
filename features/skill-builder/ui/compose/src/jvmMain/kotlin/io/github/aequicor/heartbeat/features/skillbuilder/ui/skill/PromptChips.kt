package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens

private val TokenPattern = Regex("""(?<!\$)\$\{([A-Za-z_][A-Za-z0-9_.]*)\}""")

/** Offsets in the editable value always refer to the literal template, including on copy/paste. */
internal class PromptChips(
    private val stage: PromptStage,
    private val raw: String,
    private val variableInk: Color = Tokens.VariableInk,
) : VisualTransformation {

    data class Chip(val source: TextRange, val shown: TextRange, val name: String)

    data class Area(val bounds: Rect, val chip: Chip)

    val chips = mutableListOf<Chip>()
    val display = buildAnnotatedString {
        var next = 0
        TokenPattern.findAll(raw).forEach { token ->
            val name = token.groupValues[1]
            val label = stage.variableLabel(name) ?: return@forEach
            append(raw.substring(next, token.range.first))
            val start = length
            withStyle(SpanStyle(color = variableInk, fontSize = Tokens.HeaderTitleSize,
                fontWeight = FontWeight.Medium)) {
                append("\u00a0" + label.replace(' ', '\u00a0') + "\u00a0")
            }
            next = token.range.last + 1
            chips += Chip(TextRange(token.range.first, next), TextRange(start, length), name)
        }
        append(raw.substring(next))
    }

    private val offsets = object : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int = map(offset, true)

        override fun transformedToOriginal(offset: Int): Int = map(offset, false)
    }

    override fun filter(text: AnnotatedString): TransformedText =
        if (text.text == raw) TransformedText(display, offsets)
        else PromptChips(stage, text.text, variableInk).filter(text)

    fun expand(selection: TextRange): TextRange {
        val first = chips.firstOrNull { selection.min > it.source.start && selection.min < it.source.end }
        val last = chips.firstOrNull { selection.max > it.source.start && selection.max < it.source.end }
        return TextRange(first?.source?.start ?: selection.min, last?.source?.end ?: selection.max)
    }

    /** Limit both paint and hit testing to the actual chip segment on each line. */
    fun areas(layout: TextLayoutResult?, height: Float): List<Area> {
        if (layout == null || layout.layoutInput.text != display) return listOf()
        return buildList {
            for (chip in chips) {
                val start = layout.getLineForOffset(chip.shown.min)
                val end = layout.getLineForOffset(chip.shown.max - 1)
                for (line in start..end) {
                    val first = maxOf(chip.shown.min, layout.getLineStart(line))
                    val last = minOf(chip.shown.max, layout.getLineEnd(line))
                    if (first >= last) continue
                    val box = layout.getPathForRange(first, last).getBounds()
                    val top = box.center.y - height / 2
                    add(Area(Rect(box.left, top, box.right, top + height), chip))
                }
            }
        }
    }

    private fun map(offset: Int, forward: Boolean): Int {
        var shift = 0
        for (chip in chips) {
            val from = if (forward) chip.source else chip.shown
            val to = if (forward) chip.shown else chip.source
            if (offset < from.start) break
            if (offset <= from.end) {
                return if (offset - from.start < from.end - offset) to.start else to.end
            }
            shift = to.end - from.end
        }
        return offset + shift
    }
}
