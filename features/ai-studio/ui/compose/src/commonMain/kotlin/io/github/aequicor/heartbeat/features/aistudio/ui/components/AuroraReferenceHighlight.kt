package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceJump
import kotlinx.coroutines.CompletableDeferred
import ru.aequicor.uikit.motion.ReferenceHighlight

internal class AuroraReferenceHighlight(val jump: AuroraReferenceJump) {

    private val opacity = ReferenceHighlight()
    private val messagePositioned = CompletableDeferred<Unit>()
    private val targetPositioned = CompletableDeferred<Unit>()

    val alpha: Float get() = opacity.alpha

    suspend fun show(reducedMotion: Boolean, positionMessage: suspend () -> Unit) {
        positionMessage()
        messagePositioned.complete(Unit)
        targetPositioned.await()
        opacity.show(reducedMotion)
    }

    suspend fun revealTarget(positionTarget: suspend () -> Unit) {
        messagePositioned.await()
        if (targetPositioned.isCompleted) return
        positionTarget()
        targetPositioned.complete(Unit)
    }
}
