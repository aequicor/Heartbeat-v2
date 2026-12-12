package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme

@Composable
internal fun workLabelCascade(
    text: String,
    enabled: Boolean,
    layout: () -> TextLayoutResult?,
): Modifier {
    if (!enabled || HbTheme.motion == HbMotionPreference.Reduced) return Modifier
    return animatedWorkLabel(text, layout)
}

@Composable
private fun animatedWorkLabel(text: String, layout: () -> TextLayoutResult?): Modifier {
    // The new layout owns geometry and semantics. Keep the old layout only for painting its exit.
    val outgoing = remember(text) {
        layout()?.takeIf {
            val previous = it.layoutInput.text.text
            previous.isNotEmpty() && !text.startsWith(previous)
        }
    } ?: return Modifier
    val clock = remember(outgoing, text) { Animatable(0f) }
    LaunchedEffect(clock) {
        clock.animateTo(CascadeDuration.toFloat(), tween(CascadeDuration, easing = LinearEasing))
    }
    return Modifier.drawWithCache {
        val incoming = layout()?.takeIf { it.layoutInput.text.text == text }
        val leaving = outgoing.cascadeGlyphs(size.height)
        val entering = incoming?.cascadeGlyphs(size.height).orEmpty()
        onDrawWithContent {
            val elapsed = clock.value
            if (incoming == null || elapsed >= CascadeDuration) {
                drawContent()
            } else {
                clipRect {
                    drawCascadeGlyphs(outgoing, leaving, elapsed, entering = false)
                    drawCascadeGlyphs(incoming, entering, elapsed, entering = true)
                }
            }
        }
    }
}

private data class CascadeGlyph(val path: Path, val top: Float, val bottom: Float)

private fun TextLayoutResult.cascadeGlyphs(height: Float): List<CascadeGlyph> = buildList {
    val text = layoutInput.text.text
    for (line in 0 until lineCount) {
        val top = getLineTop(line)
        if (top >= height) break
        val bottom = getLineBottom(line)
        val end = getLineEnd(line, visibleEnd = true)
        var start = getLineStart(line)
        while (start < end) {
            var next = start + 1
            while (next < end && text.continuesGlyph(next)) {
                next++
            }
            if (!text[start].isWhitespace()) {
                val visibleEnd = if (next == end && isLineEllipsized(line)) getLineEnd(line) else next
                add(CascadeGlyph(getPathForRange(start, visibleEnd), top, bottom))
            }
            start = next
        }
    }
}

private fun DrawScope.drawCascadeGlyphs(
    layout: TextLayoutResult,
    glyphs: List<CascadeGlyph>,
    elapsed: Float,
    entering: Boolean,
) {
    val stagger = minOf(LetterStaggerMs, CascadeWindowMs.toFloat() / glyphs.size.coerceAtLeast(1))
    val duration = if (entering) EnterMs else ExitMs
    val staggerScale = if (entering) 1f else 0.5f
    val direction = if (entering) 1f else -1f
    val settled = Path()
    for ((index, glyph) in glyphs.withIndex()) {
        val fraction = ((elapsed - index * stagger * staggerScale) / duration).coerceIn(0f, 1f)
        val eased = LinearOutSlowInEasing.transform(fraction)
        val alpha = if (entering) eased else 1f - eased
        if (alpha == 1f) {
            settled.addPath(glyph.path)
        } else if (alpha > 0f) {
            val dy = (glyph.bottom - glyph.top) * (1f - alpha) * direction
            clipRect(top = glyph.top, bottom = glyph.bottom) {
                translate(top = dy) { clipPath(glyph.path) { drawText(layout, topLeft = Offset.Zero, alpha = alpha) } }
            }
        }
    }
    if (!settled.isEmpty) clipPath(settled) { drawText(layout) }
}

private val CombiningMarks = setOf(
    CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK,
)
private const val ZeroWidthJoiner = '\u200D'
private const val LetterStaggerMs = 25f
private const val CascadeWindowMs = 150
private const val EnterMs = 200
private const val ExitMs = 160
private const val CascadeDuration = EnterMs + CascadeWindowMs

private fun String.continuesGlyph(index: Int): Boolean {
    val character = this[index]
    return character.isLowSurrogate() || character.category in CombiningMarks ||
        character == ZeroWidthJoiner || this[index - 1] == ZeroWidthJoiner
}
