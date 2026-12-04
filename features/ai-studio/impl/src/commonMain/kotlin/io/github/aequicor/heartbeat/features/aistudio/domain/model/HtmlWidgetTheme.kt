package io.github.aequicor.heartbeat.features.aistudio.domain.model

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

internal class HtmlWidgetTheme(
    private val tokens: Map<String, String>,
    private val widthCssPx: Int?,
) : AbstractCoroutineContextElement(Key) {

    fun prompt(): String = buildString {
        if (widthCssPx != null) {
            appendLine("Текущая доступная ширина контейнера виджета — $widthCssPx CSS px.")
            appendLine("Используй эту ширину для проверки вёрстки и сохраняй её адаптивной при изменении контейнера.")
            appendLine()
        }
        appendLine("Вставь этот блок :root во встроенный CSS и используй его значения через var().")
        appendLine("Применяй размеры шрифта и высоты строк напрямую.")
        appendLine("```css")
        appendLine(":root {")
        tokens.forEach { (name, value) -> appendLine("  --hb-$name: $value;") }
        appendLine("}")
        append("```")
    }

    companion object Key : CoroutineContext.Key<HtmlWidgetTheme>
}
