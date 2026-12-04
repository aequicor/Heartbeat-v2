package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.IntSize
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditAnnotation
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
internal class HtmlViewportUiTest {

    @Test
    fun switchingModesChangesTheActualPageConstraintsEvenWhenTheSurfaceFitsOnScreen() =
        runDesktopComposeUiTest(950, 620) {
            val measured = AtomicReference(IntSize.Zero)
            val available = IntSize(950, 560)
            setContent {
                HbTheme {
                    var mode by remember { mutableStateOf(HtmlViewportMode.Desktop) }
                    var free by remember { mutableStateOf<IntSize?>(null) }
                    var zoom by remember { mutableFloatStateOf(100f) }
                    val density = LocalDensity.current
                    val viewport = htmlViewportSize(mode, free, available, zoom)
                    Column(Modifier.fillMaxSize()) {
                        FittedHtmlViewport(
                            viewport, Modifier.weight(1f), desktop = mode == HtmlViewportMode.Desktop, zoom = zoom,
                        ) {
                            Box(Modifier.fillMaxSize().onSizeChanged {
                                measured.set(with(density) {
                                    IntSize(it.width.toDp().value.roundToInt(), it.height.toDp().value.roundToInt())
                                })
                            })
                        }
                        if (mode != HtmlViewportMode.Desktop) {
                            HtmlViewportDimensions(viewport, true, false) { free = it }
                        }
                        HtmlViewportMenu(mode, enabled = true, touch = false) {
                            free = null
                            mode = it
                        }
                        HtmlViewerZoom(zoom.roundToInt(), enabled = true, touch = false) { zoom = it.toFloat() }
                    }
                }
            }

            fun select(current: String, item: String) {
                onNodeWithContentDescription("Размер области рендеринга: $current").performClick()
                onNodeWithText(item).performClick()
            }

            waitUntil { measured.get() == available }
            onNodeWithContentDescription("Уменьшить масштаб").performClick()
            waitUntil { measured.get() == IntSize(1267, 747) }
            onNodeWithContentDescription("Масштаб 75%. Сбросить").performClick()

            select("Desktop", "Phone · 390 × 844")
            waitUntil { measured.get() == IntSize(390, 844) }
            onNodeWithContentDescription("Увеличить масштаб").performClick()
            waitUntil { measured.get() == IntSize(390, 844) }
            select("Phone", "Tablet · 768 × 1024")
            waitUntil { measured.get() == IntSize(768, 1024) }
            onNodeWithContentDescription("Ширина").performTextReplacement("700")
            onNodeWithText("Применить").performClick()
            waitUntil { measured.get() == IntSize(700, 1024) }
            onNodeWithContentDescription("Масштаб 125%. Сбросить").performClick()

            select("Tablet", "Свободный")
            waitUntil { measured.get() == available }
            onNodeWithContentDescription("Ширина").performTextReplacement("430")
            onNodeWithContentDescription("Высота").performTextReplacement("705")
            onNodeWithText("Применить").performClick()
            waitUntil { measured.get() == IntSize(430, 705) }
            select("Свободный", "Desktop")
            waitUntil { measured.get() == available }
        }

    @Test
    fun markupKeepsDomMarkersAcrossSizesAndRestoresDrawingAtItsOriginalSize() {
        val editor = HtmlMarkupEditor(HtmlMarkupDraft())
        val phone = IntSize(390, 844)
        val tablet = IntSize(768, 1024)
        val stroke = ImageEditAnnotation.Brush(listOf(Offset(132f, 64f)), Color.Red, 4f)
        editor.useViewport(phone)
        editor.draft.add(stroke)
        editor.draft.saveMark(HtmlMarkupTarget("#item", "Item", 0f, 0f, 20f, 20f), "Comment")
        editor.useViewport(tablet)
        assertEquals(emptyList(), editor.draft.strokes)
        assertEquals("#item", editor.draft.marks.single().target.selector)
        editor.useViewport(phone)
        assertEquals(listOf(stroke), editor.draft.strokes)
    }
}
