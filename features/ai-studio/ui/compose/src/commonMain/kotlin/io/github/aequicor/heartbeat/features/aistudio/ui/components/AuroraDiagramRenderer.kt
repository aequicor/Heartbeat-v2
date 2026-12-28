package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.ExperimentalResourceApi
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.seconds

private val diagramQueue = Mutex()
private const val MaxDiagramSourceLength = 32_768
// Cold start spawns cef_server and loads the diagram engine; measured renders on slow hosts
// exceed 60 s, so the budget covers the queue wait plus the cold start.
private val renderTimeout = 120.seconds
private const val MaxEncodedPngLength = 3_000_000
private const val MaxEncodedSvgLength = 2_000_000
private const val PngResultPrefix = "ok:"
private const val MaxDiagramPixelScale = 8f

// Fractional scales down to 1 device px per logical px: the previewer asks for exactly the size it
// displays, and any floor above that would re-introduce minification (which drops thin connectors).
private const val MinDiagramPixelScale = 1f

internal fun String.exceedsDiagramLimit(): Boolean = length > MaxDiagramSourceLength

@Composable
internal expect fun BindAuroraDiagramContext()

/** A rasterized diagram plus its logical (SVG) size, so any pixel scale displays at the right size. */
internal class RenderedDiagram(
    val bitmap: ImageBitmap,
    val logicalSize: Size,
    val png: ByteArray,
    val svg: ByteArray? = null,
    val geometry: PlantUmlGeometry? = null,
)

@Suppress("InjectDispatcher") // Direct callers also decode the preview off the UI thread.
internal suspend fun renderAuroraDiagram(
    format: String, source: String, pixelScale: Float = 2f, clearBackground: Boolean = false,
): RenderedDiagram {
    val language = format.lowercase()
    require(language == "mermaid" || language == "plantuml") { "Unknown diagram format" }
    require(source.isNotBlank() && !source.exceedsDiagramLimit()) { "Invalid diagram source size" }
    require(pixelScale.isFinite() && pixelScale in MinDiagramPixelScale..MaxDiagramPixelScale) { "Invalid diagram pixel scale" }
    // The timeout must cover the queue wait too: a stuck owner would otherwise leave waiters in an
    // endless «Подготавливаю диаграмму…» with neither a result nor an error.
    return withTimeoutOrNull(renderTimeout) {
        diagramQueue.withLock {
            withContext(Dispatchers.Default) { renderAuroraDiagramOnPlatform(language, source, pixelScale, clearBackground) }
        }
    } ?: error("Diagram renderer timed out")
}

internal object DiagramWeb {
    const val Origin = "https://aurora-diagram.invalid"
    const val Entry = "$Origin/index.html"
    const val ContentPolicy = "default-src 'none'; " +
        "script-src 'self' 'wasm-unsafe-eval'; style-src 'unsafe-inline'; " +
        "img-src blob: data:; worker-src 'self' blob:; " +
        "base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
}

private const val DiagramAssetPath = "files/aurora-diagram/"
private val diagramEngineAssets = mapOf(
    "index.html" to "text/html",
    "renderer.js" to "text/javascript",
    "mermaid.min.js" to "text/javascript",
    "plantuml.js" to "text/javascript",
    "viz-global.js" to "text/javascript",
    "themes.js" to "text/javascript",
    "openiconic.js" to "text/javascript",
    "emoji.js" to "text/javascript",
    "c4.min.js" to "text/javascript",
)

internal class DiagramAsset(val mimeType: String, val bytes: ByteArray)

@OptIn(ExperimentalResourceApi::class)
internal suspend fun readDiagramAsset(url: String): DiagramAsset? {
    val prefix = "${DiagramWeb.Origin}/"
    if (!url.startsWith(prefix)) return null
    val name = url.removePrefix(prefix)
    return diagramEngineAssets[name]?.let { mimeType ->
        DiagramAsset(mimeType, Res.readBytes(DiagramAssetPath + name))
    }
}

internal fun diagramRequest(format: String, source: String, pixelScale: Float, clearBackground: Boolean): String =
    "window.startAuroraDiagram('$format', '${Base64.encode(source.encodeToByteArray())}', $pixelScale, $clearBackground)"

internal class DecodedDiagram(val bytes: ByteArray, val logicalSize: Size, val svg: ByteArray?)

internal fun decodeDiagramResult(result: String): DecodedDiagram {
    if (result.startsWith("mermaid-syntax:")) {
        throw MermaidSyntaxException(result.removePrefix("mermaid-syntax:").toIntOrNull()?.takeIf { it > 0 })
    }
    if (result.startsWith("syntax:")) {
        throw PlantUmlSyntaxException(result.removePrefix("syntax:").toIntOrNull()?.takeIf { it > 0 })
    }
    check(result.startsWith(PngResultPrefix) && result.length <= MaxEncodedPngLength + MaxEncodedSvgLength + 64) {
        "Diagram preview failed"
    }
    val payload = result.removePrefix(PngResultPrefix)
    val widthEnd = payload.indexOf(':')
    val heightEnd = payload.indexOf(':', widthEnd + 1)
    val width = payload.substring(0, widthEnd.coerceAtLeast(0)).toFloatOrNull()
    val height = if (widthEnd >= 0) payload.substring(widthEnd + 1, heightEnd.coerceAtLeast(widthEnd + 1)).toFloatOrNull() else null
    check(widthEnd > 0 && heightEnd > widthEnd && width != null && height != null && width > 0 && height > 0) {
        "Diagram preview failed"
    }
    val svgSeparator = payload.indexOf(':', heightEnd + 1)
    val png = if (svgSeparator < 0) payload.substring(heightEnd + 1) else payload.substring(heightEnd + 1, svgSeparator)
    val svg = if (svgSeparator < 0) null else payload.substring(svgSeparator + 1)
    check(png.length <= MaxEncodedPngLength && (svg?.length ?: 0) <= MaxEncodedSvgLength) { "Diagram preview failed" }
    return DecodedDiagram(Base64.decode(png), Size(width, height), svg?.let(Base64::decode))
}

internal expect suspend fun renderAuroraDiagramOnPlatform(
    format: String, source: String, pixelScale: Float, clearBackground: Boolean,
): RenderedDiagram
