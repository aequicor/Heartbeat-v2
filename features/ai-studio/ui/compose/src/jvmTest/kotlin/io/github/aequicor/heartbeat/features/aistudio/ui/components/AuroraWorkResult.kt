package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyHistoryContent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection.Kind
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors

// Original display used by the pre-migration interaction and pixel regression tests.
@Composable
internal fun AuroraWorkResult(
    text: String,
    content: ReplyHistoryContent?,
    touch: Boolean,
    modifier: Modifier = Modifier,
    color: Color = AuroraColors.WorkInk,
    reveal: Boolean = false,
    animateOnEntry: Boolean = false,
    stepId: String? = null,
) {
    val selection = rememberSelectionState()
    val promotion = LocalAuroraReplyPromotion.current
    if (promotion != null) {
        DisposableEffect(promotion, stepId) {
            onDispose { promotion.forgetBody(stepId) }
        }
    }
    val workSelections = LocalAuroraWorkResultSelections.current
    if (workSelections != null) {
        DisposableEffect(workSelections, selection) {
            workSelections.register(selection)
            onDispose { workSelections.remove(selection) }
        }
    }
    val markdown = content?.takeUnless { it.plain }
    val movable = if (promotion == null) null else remember(stepId) { AuroraReplyPromotion.MovableBody() }
    if (movable != null) SideEffect { movable.update(text, markdown) }
    val source = LocalAuroraReferenceRow.current?.source?.copy(kind = Kind.InterimResult, stepId = stepId)
    AuroraReferenceRegion(source, text, selection, modifier) {
        SelectionContainer(state = selection) {
            val bounds = if (promotion == null || movable == null) Modifier else Modifier.onGloballyPositioned {
                promotion.recordBody(stepId, movable, it)
            }
            Column(bounds) {
                val style = auroraMessageStyle().copy(color = color)
                if (movable == null) {
                    val markdownBody: @Composable () -> Unit = {
                        AuroraMarkdownContent(
                            text, markdown, selection, style, touch, sizeWorkResult = markdown != null,
                        )
                    }
                    if (reveal) AuroraWorkReveal(animateOnEntry, answerWords = true, content = markdownBody)
                    else markdownBody()
                } else {
                    movable.show(
                        selection, style, touch, interim = true,
                        source = text, history = markdown, revealOnEntry = animateOnEntry.takeIf { reveal },
                    )
                }
            }
        }
    }
}
