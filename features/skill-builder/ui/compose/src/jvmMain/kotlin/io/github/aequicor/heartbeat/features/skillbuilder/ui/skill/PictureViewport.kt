package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize

internal class PictureViewport(private val width: Int, private val height: Int) {

    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    private var size = IntSize.Zero

    fun resize(next: IntSize) {
        size = next
        pan(Offset.Zero)
    }

    fun zoom(factor: Float, pointer: Offset? = null) {
        val next = (scale * factor).coerceIn(1f, 16f)
        val anchor = pointer?.minus(Offset(size.width / 2f, size.height / 2f)) ?: Offset.Zero
        val delta = (offset - anchor) * (next / scale - 1f)
        scale = next
        pan(delta)
    }

    fun pan(delta: Offset) {
        val fit = minOf(size.width.toFloat() / width, size.height.toFloat() / height)
        val x = ((width * fit * scale - size.width) / 2f).coerceAtLeast(0f)
        val y = ((height * fit * scale - size.height) / 2f).coerceAtLeast(0f)
        offset = if (scale == 1f) Offset.Zero else Offset(
            (offset.x + delta.x).coerceIn(-x, x),
            (offset.y + delta.y).coerceIn(-y, y),
        )
    }
}
