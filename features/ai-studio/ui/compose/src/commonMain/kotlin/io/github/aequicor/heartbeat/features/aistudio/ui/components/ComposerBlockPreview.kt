package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.font.FontFamily
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ComposerBlockPreview(
    val source: String,
    val table: PreparedTable? = null,
    val diagram: RenderedDiagram? = null,
    val error: String? = null,
    val height: Int = 0,
)

// Rendering can fail in a platform renderer or in syntax parsing. Neither may hide the draft.
@Suppress("TooGenericExceptionCaught", "InjectDispatcher")
internal suspend fun ComposerBlock.preparePreview(
    cache: AuroraDiagramPreviews,
    monospace: FontFamily,
    ink: AuroraRichInk,
): ComposerBlockPreview {
    fun error(message: String) = ComposerBlockPreview(source, error = message)
    return try {
        when (content) {
            is ReplyBlock.Table -> {
                val table = withContext(Dispatchers.Default) { PreparedTable.prepare(content, monospace, start, ink) }
                if (table == null) error("Проверьте заголовок таблицы") else ComposerBlockPreview(source, table = table)
            }
            is ReplyBlock.Diagram -> when {
                !content.closed -> error("Закройте блок $label")
                content.source.isBlank() -> error("Добавьте исходный текст $label")
                content.source.exceedsDiagramLimit() -> error("Слишком длинная диаграмма $label")
                else -> ComposerBlockPreview(source, diagram = cache.preview(label, content.source))
            }
            else -> error("Проверьте строку разделителей таблицы")
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        error(failure.hint(label))
    }
}

private fun Exception.hint(label: String): String {
    val line = when (this) {
        is MermaidSyntaxException -> this.line
        is PlantUmlSyntaxException -> this.line
        else -> null
    }
    return if (line != null) "$label · Ошибка в строке $line" else "Не удалось отобразить $label"
}
