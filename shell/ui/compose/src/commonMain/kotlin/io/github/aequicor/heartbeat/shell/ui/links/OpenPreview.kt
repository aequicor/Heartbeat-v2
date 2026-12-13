package io.github.aequicor.heartbeat.shell.ui.links

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import io.github.aequicor.heartbeat.navigation.compose.ExternalFile

/** The surface exposes only the operations supported for this verified resource. */
internal class OpenPreview(
    val name: String,
    val location: String,
    val detail: String,
    val text: String? = null,
    val image: ImageBitmap? = null,
    val revealLabel: String? = null,
    val revealOnly: Boolean = false,
    val launch: suspend (OpenAction) -> Unit,
)

@Composable
internal expect fun rememberOpenPlatform(): OpenPlatform

internal interface OpenPlatform {

    fun website(url: String): OpenPreview?

    suspend fun file(file: ExternalFile): OpenPreview?
}

internal fun String.unsafeDisplay(): Boolean = any {
    it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' || it in "\u200e\u200f\u061c"
}

internal fun ByteArray.textSample(): String? {
    val text = decodeToString().trimStart('\uFEFF')
    if (text.take(PreviewCharacters).any { it.isISOControl() && it !in "\n\r\t" || it == '\uFFFD' }) return null
    return text.take(PreviewCharacters).map { if (it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069') '�' else it }
        .joinToString("").trim().ifBlank { null }
}

internal fun displaySize(bytes: Long): String = when {
    bytes < 0 -> "Размер неизвестен"
    bytes < Kibibyte -> "$bytes Б"
    bytes < Kibibyte * Kibibyte -> "${bytes / Kibibyte} КБ"
    else -> "${bytes / (Kibibyte * Kibibyte)} МБ"
}

private const val PreviewCharacters = 520
private const val Kibibyte = 1024
