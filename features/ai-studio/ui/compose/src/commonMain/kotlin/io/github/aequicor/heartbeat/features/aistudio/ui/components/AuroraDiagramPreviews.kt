package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

// Every visible row in one chat shares this bounded cache, including its modal viewer.
@Suppress("CompositionLocalAllowlist", "NoNonPrivateGlobalVariables")
internal val LocalDiagramPreviews = staticCompositionLocalOf<AuroraDiagramPreviews?> { null }

/** The visible row owns the rendering job. Only finished previews survive row disposal. */
internal class AuroraDiagramPreviews(
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    private val render: suspend (String, String, Float, Boolean) -> RenderedDiagram = ::renderAuroraDiagram,
) {

    private data class Source(val format: String, val text: String, val scale: Float, val clearBackground: Boolean)

    private val rendering = Mutex()
    private val previews = linkedMapOf<Source, RenderedDiagram>()
    private var bytes = 0L

    /** Reason of the last failed render, surfaced by overlay viewers that only peek the cache. */
    var lastFailure: String? = null
        private set

    /**
     * Pixel scale the open previewer displays right now: viewport fit times zoom. The overlay window
     * measures it and publishes the request here; only the main window pumps the diagram browser, so
     * that one renders at this scale. Zero means the previewer has not measured its viewport yet.
     */
    private val _viewerPixelScale = MutableStateFlow(0f)
    val viewerPixelScale: StateFlow<Float> = _viewerPixelScale.asStateFlow()

    /** Round to a coarse step so cache keys stay stable and one wheel gesture asks for one raster. */
    fun requestViewerPixelScale(scale: Float) {
        val bounded = scale.coerceIn(MinViewerPixelScale, MaxViewerPixelScale)
        _viewerPixelScale.value = (bounded * ScaleSteps).roundToInt() / ScaleSteps
    }

    /** Cached render without triggering a new one; overlay windows display what the main window rendered. */
    fun peek(format: String, text: String, pixelScale: Float = 2f): RenderedDiagram? =
        previews[Source(format, text, pixelScale, clearBackground = false)]

    suspend fun preview(
        format: String,
        text: String,
        pixelScale: Float = 2f,
        clearBackground: Boolean = false,
    ): RenderedDiagram = withContext(worker) {
        // Bound the cache lock wait too: a long render behind the lock must fail visibly
        // instead of leaving waiters in an endless «Подготавливаю диаграмму…».
        withTimeoutOrNull(cacheWaitTimeout) {
            rendering.withLock {
                val key = Source(format, text, pixelScale, clearBackground)
                previews.remove(key)?.let { hit ->
                    previews[key] = hit
                    return@withLock hit
                }
                val rendered = try {
                    render(format, text, pixelScale, clearBackground).also { lastFailure = null }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    lastFailure = failure.message
                    throw failure
                }
                val cost = sizeOf(key, rendered)
                if (cost <= MaxBytes) {
                    while (previews.isNotEmpty() && (bytes + cost > MaxBytes || previews.size >= MaxEntries)) {
                        val oldest = previews.entries.first()
                        bytes -= sizeOf(oldest.key, oldest.value)
                        previews.remove(oldest.key)
                    }
                    previews[key] = rendered
                    bytes += cost
                }
                rendered
            }
        } ?: run {
            val reason = "очередь рендера занята дольше ${cacheWaitTimeout.inWholeSeconds} с"
            lastFailure = reason
            error(reason)
        }
    }

    private fun sizeOf(key: Source, rendered: RenderedDiagram): Long =
        rendered.bitmap.width.toLong() * rendered.bitmap.height * RgbaBytes + rendered.png.size + (rendered.svg?.size ?: 0) + key.text.length.toLong() * 2

    private companion object {
        const val RgbaBytes = 4
        const val MaxEntries = 32

        // Bounds of renderer.js rasterize(); 1 px per logical px is the least that keeps text legible.
        const val MinViewerPixelScale = 1f
        const val MaxViewerPixelScale = 8f
        const val ScaleSteps = 20f

        // High-scale previewer rasters reach ~16M pixels (64 MB RGBA); the budget must hold them.
        const val MaxBytes = 128L * 1024 * 1024
        val cacheWaitTimeout = 150.seconds
    }
}
