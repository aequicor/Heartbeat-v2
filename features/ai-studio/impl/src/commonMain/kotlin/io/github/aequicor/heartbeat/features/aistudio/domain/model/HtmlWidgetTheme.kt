package io.github.aequicor.heartbeat.features.aistudio.domain.model

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

internal class HtmlWidgetTheme(private val tokens: Map<String, String>) : AbstractCoroutineContextElement(Key) {

    fun prompt(): String = buildString {
        appendLine("Готовые токены Heartbeat Lab для виджета. Вставь их в CSS и используй через var().")
        appendLine("Размеры шрифта и высоты строк уже учитывают масштаб текста. Применяй их напрямую.")
        appendLine("```css")
        appendLine(":root {")
        tokens.forEach { (name, value) -> appendLine("  --hb-$name: $value;") }
        appendLine("}")
        append("```")
    }

    companion object Key : CoroutineContext.Key<HtmlWidgetTheme> {
        val Light = HtmlWidgetTheme(
            mapOf(
                "canvas" to "#FFFFFF",
                "surface" to "#FFFFFF",
                "surface-subtle" to "#F4F3F2",
                "text" to "#20232A",
                "text-secondary" to "#555D68",
                "border" to "#CDD7CC",
                "accent" to "#3F1D62",
                "action" to "#3F1D62",
                "on-action" to "#FFFFFF",
                "selection" to "#E5D9F5",
                "on-selection" to "#3F1D62",
                "focus" to "#3F1D62",
                "font-family" to "system-ui, sans-serif",
                "body-size" to "16px",
                "body-line-height" to "24px",
                "title-size" to "20px",
                "title-line-height" to "28px",
            ),
        )
    }
}
