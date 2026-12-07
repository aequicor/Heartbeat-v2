package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyHistoryContent
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import kotlin.math.roundToInt

internal val LocalAuroraReplyPromotion = staticCompositionLocalOf<AuroraReplyPromotion?> { null }
internal val LocalAuroraPromotedReplyHeights = staticCompositionLocalOf<AuroraReplyPromotion.Heights?> { null }

internal class AuroraReplyPromotion {

    private val bodies = mutableMapOf<String?, Body>()
    private var origin = Offset.Zero
    private var height = 0
    private var width = 0
    var interimLineEnd = 0

    fun recordLayout(coordinates: LayoutCoordinates) {
        origin = coordinates.positionInRoot()
        height = coordinates.size.height
        width = coordinates.size.width
    }

    fun recordBody(stepId: String?, body: MovableBody, coordinates: LayoutCoordinates) {
        if (coordinates.size.height > 0) bodies[stepId] = Body(body, coordinates.positionInRoot())
    }

    fun forgetBody(stepId: String?) {
        bodies.remove(stepId)
    }

    fun startingHeights(reply: Reply, horizontalInset: Int, topInset: Int, originalEndInset: Int): Heights? {
        if (reply.text.isEmpty()) return null
        val standalone = reply.steps.isEmpty()
        val body = bodies.entries.singleOrNull { (step, body) ->
            val remaining = if (step == null) reply.interim else reply.steps.firstOrNull { it.id == step }?.result
            val source = body.content.source
            val sameAnswer = source == reply.text || standalone && body.content.isPlain &&
                reply.historyContent?.plain != false && source.isNotEmpty() && reply.text.startsWith(source)
            sameAnswer && remaining != source
        }?.value ?: return null
        val bodyOffset = body.position - origin
        // Split the previous row at the final text's origin, including its normal top inset.
        // This keeps both the text baseline and the total height stable on the first frame.
        val work = if (standalone) 0 else bodyOffset.y.roundToInt() - topInset
        if (work !in 0 until height || !standalone && work == 0) return null
        val previousBodyHeight = (height - work - topInset)
            .takeIf { !standalone || reply.result == null && reply.artifacts.isEmpty() }
        val paragraph = body.content.interimParagraph?.takeIf {
            standalone && previousBodyHeight != null && horizontalInset < bodyOffset.x && body.content.isPlain &&
                it.lineCount > 1 && '\n' !in it.layoutInput.text.text && it.layoutInput.text.spanStyles.isEmpty() &&
                reply.text.withoutTrailingBlankLines().startsWith(it.layoutInput.text.text)
        }
        return Heights(
            work, height - work, bodyOffset.x.roundToInt() - horizontalInset, originalEndInset, width, body.content,
            previousBodyHeight, if (interimLineEnd > 0) topInset + interimLineEnd else 0,
            paragraph,
        )
    }

    private data class Body(val content: MovableBody, val position: Offset)

    class Heights(
        val work: Int,
        val answer: Int,
        private val initialOffsetX: Int,
        private val originalEndInset: Int,
        private val initialWidth: Int,
        val body: MovableBody,
        private val previousBodyHeight: Int?,
        val markerTailEnd: Int,
        val previousParagraph: TextLayoutResult?,
    ) {

        val animatesFooter get() = previousBodyHeight != null
        val animatesStandalone get() = work == 0 && animatesFooter
        private var remaining by mutableFloatStateOf(if (work == 0 && !animatesStandalone) 0f else 1f)

        val markerOpacity get() = remaining
        val timestampOpacity get() = 1f - remaining
        var finalParagraph: TextLayoutResult? = null

        fun interpolate(start: Int, end: Int): Int = end + ((start - end) * remaining).roundToInt()

        fun paragraphStartWidth(): Int = initialWidth - 2 * originalEndInset - initialOffsetX

        fun paragraphHeight(target: Int, current: Int): Int =
            maxOf(current, interpolate(checkNotNull(previousParagraph).size.height, target))

        fun tailEnd(top: Float): Float = finalParagraph?.let {
            interpolate(markerTailEnd, (top + it.lastBaseline).roundToInt()).toFloat()
        } ?: markerTailEnd.toFloat()

        val horizontalOffset get() = (initialOffsetX * remaining).roundToInt()

        fun endInset(target: Int): Int = target + ((originalEndInset - target) * remaining).roundToInt()

        fun answerMaxWidth(maxWidth: Int): Int =
            if (work == 0) maxWidth else
                maxWidth - ((maxWidth - initialWidth).coerceAtLeast(0) * remaining).roundToInt()

        fun leadingFilesHeight(height: Int): Int = (height * (1f - remaining)).roundToInt()

        fun surfaceWidth(answerWidth: Int): Int =
            if (work == 0) answerWidth else answerWidth +
                ((initialWidth - answerWidth).coerceAtLeast(0) * remaining).roundToInt()

        fun footerHeight(bodyHeight: Int, target: Int): Int {
            val initialHeight = previousParagraph?.size?.height ?: bodyHeight
            val start = (checkNotNull(previousBodyHeight) - initialHeight).coerceAtLeast(0)
            return target + ((start - target) * remaining).roundToInt()
        }

        suspend fun settleStandalone() {
            val duration = HbMotions.Default.deliberateTransitionMs
            Animatable(remaining).animateTo(
                0f, tween(duration, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)),
            ) {
                remaining = value
            }
        }

        // Keep outgoing rows measured at their original width until the collapse finishes.
        fun workWidth(surfaceWidth: Int): Int = if (remaining > 0f) maxOf(initialWidth, surfaceWidth) else surfaceWidth

        fun followWorkHeight(height: Int, target: Int) {
            val span = work - target
            remaining = if (span <= 0) 0f else ((height - target).toFloat() / span).coerceIn(0f, 1f)
        }
    }

    /** The same Compose content moves out of the work timeline into the completed answer. */
    internal class MovableBody {

        var source = ""
            private set
        var interimParagraph: TextLayoutResult? = null
            private set
        private var history: ReplyHistoryContent? = null

        fun update(source: String, history: ReplyHistoryContent?) {
            this.source = source
            this.history = history
        }

        val document get() = history?.available
        val isPlain get() = history == null

        private val text = movableContentOf<Presentation> { frame ->
            // Reuse the paragraph at completion and settle any remaining word fades in place.
            val revealOnEntry = remember { frame.revealOnEntry }
            val body: @Composable () -> Unit = {
                AuroraMarkdownContent(
                    frame.source, frame.history, frame.selection, frame.style, frame.touch, frame.modifier,
                    sizeWorkResult = frame.interim, onTextLayout = { layout ->
                        if (frame.interim) interimParagraph = layout
                        frame.onTextLayout(layout)
                    }, htmlEmbeds = frame.htmlEmbeds,
                )
            }
            if (revealOnEntry != null) {
                AuroraWorkReveal(revealOnEntry, answerWords = true, settled = !frame.interim, content = body)
            } else body()
        }

        @Composable
        fun show(
            selection: SelectionState,
            style: TextStyle,
            touch: Boolean,
            modifier: Modifier = Modifier,
            interim: Boolean = false,
            onTextLayout: (TextLayoutResult) -> Unit = {},
            htmlEmbeds: Map<Int, @Composable () -> Unit> = emptyMap(),
            source: String = this.source,
            history: ReplyHistoryContent? = this.history,
            revealOnEntry: Boolean? = null,
        ) {
            text(Presentation(
                source, history, selection, style, touch, modifier, interim, onTextLayout, htmlEmbeds, revealOnEntry,
            ))
        }

        private data class Presentation(
            val source: String,
            val history: ReplyHistoryContent?,
            val selection: SelectionState,
            val style: TextStyle,
            val touch: Boolean,
            val modifier: Modifier,
            val interim: Boolean,
            val onTextLayout: (TextLayoutResult) -> Unit,
            val htmlEmbeds: Map<Int, @Composable () -> Unit>,
            val revealOnEntry: Boolean?,
        )
    }
}
