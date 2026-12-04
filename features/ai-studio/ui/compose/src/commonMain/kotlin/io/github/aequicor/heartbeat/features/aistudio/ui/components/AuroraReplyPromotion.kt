package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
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
import kotlin.math.roundToInt

internal val LocalAuroraReplyPromotion = staticCompositionLocalOf<AuroraReplyPromotion?> { null }
internal val LocalAuroraPromotedReplyHeights = staticCompositionLocalOf<AuroraReplyPromotion.Heights?> { null }

internal class AuroraReplyPromotion {

    private val bodies = mutableMapOf<String?, Body>()
    private var origin = Offset.Zero
    private var height = 0
    private var width = 0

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
        if (reply.steps.isEmpty() || reply.text.isEmpty()) return null
        val body = bodies.entries.singleOrNull { (step, body) ->
            val remaining = if (step == null) reply.interim else reply.steps.firstOrNull { it.id == step }?.result
            body.content.source == reply.text && remaining != reply.text
        }?.value ?: return null
        val bodyOffset = body.position - origin
        // Split the previous row at the final text's origin, including its normal top inset.
        // This keeps both the text baseline and the total height stable on the first frame.
        val work = bodyOffset.y.roundToInt() - topInset
        if (work !in 1 until height) return null
        return Heights(
            work, height - work, bodyOffset.x.roundToInt() - horizontalInset, originalEndInset, width, body.content,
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
    ) {

        private var remaining by mutableFloatStateOf(1f)

        val horizontalOffset get() = (initialOffsetX * remaining).roundToInt()

        fun endInset(target: Int): Int = target + ((originalEndInset - target) * remaining).roundToInt()

        fun answerMaxWidth(maxWidth: Int): Int =
            maxWidth - ((maxWidth - initialWidth).coerceAtLeast(0) * remaining).roundToInt()

        fun leadingFilesHeight(height: Int): Int = (height * (1f - remaining)).roundToInt()

        fun surfaceWidth(answerWidth: Int, fraction: Float): Int =
            answerWidth + ((initialWidth - answerWidth).coerceAtLeast(0) * fraction).roundToInt()

        fun followWorkHeight(height: Int, target: Int) {
            val span = work - target
            remaining = if (span <= 0) 0f else ((height - target).toFloat() / span).coerceIn(0f, 1f)
        }
    }

    /** The same Compose content moves out of the work timeline into the completed answer. */
    internal class MovableBody {

        var source = ""
            private set
        private var history: ReplyHistoryContent? = null

        fun update(source: String, history: ReplyHistoryContent?) {
            this.source = source
            this.history = history
        }

        val document get() = history?.available

        private val text = movableContentOf<Presentation> { frame ->
            AuroraMarkdownContent(
                frame.source, frame.history, frame.selection, frame.style, frame.touch, frame.modifier,
                sizeWorkResult = frame.interim, onTextLayout = frame.onTextLayout, htmlEmbeds = frame.htmlEmbeds,
            )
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
        ) {
            text(Presentation(source, history, selection, style, touch, modifier, interim, onTextLayout, htmlEmbeds))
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
        )
    }
}
