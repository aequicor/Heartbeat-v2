package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntSize
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout
import org.cef.browser.CefBrowser
import org.cef.handler.CefScreenInfo
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.awt.Canvas
import java.awt.EventQueue
import java.awt.Point
import java.awt.Rectangle
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import javax.swing.Timer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt

internal class HtmlBrowserSurface(inline: Boolean) : Canvas() {

    @Volatile
    var autoHeight = inline
        private set

    private var layoutSize = IntSize(1, 1)
    private var layoutDensity = 1f
    private var rasterScale = 1f
    private var emulatedDensity: Double? = null

    @Volatile
    private var viewport = Rectangle(0, 0, 1, 1)

    @Volatile
    private var scale = 1.0

    @Volatile
    private var documentLoaded = false

    @Volatile
    private var measuringHeight = false

    @Volatile
    private var measurement = 0L

    @Volatile
    private var inputFrameHold: Timer? = null

    @Volatile
    private var measurementInput: Timer? = null

    @Volatile
    private var pendingHeight: PendingHeight? = null

    @Volatile
    private var contentEdgeDeadline = 0L

    private var edgeFallback: Timer? = null
    private var displayedContentEdge = false

    private val page = mutableStateOf<PaintedFrame?>(null)
    private val popup = mutableStateOf<ImageBitmap?>(null)
    private val popupBounds = mutableStateOf(Rectangle())

    val pageFrame get() = page.value?.bitmap
    val pageFrameSize get() = page.value?.logicalSize
    val currentPageFrame get() = page.value?.takeIf {
        it.logicalSize.width == viewport.width && it.logicalSize.height == viewport.height
    }?.bitmap
    val popupFrame get() = popup.value
    val popupPosition get() = popupBounds.value.location
    val popupSize get() = popupBounds.value.size

    fun documentLoaded(browser: CefBrowser) {
        documentLoaded = true
        updateRasterDensity(browser)
        invalidateFrame.invoke(browser)
    }

    fun startMeasurement() {
        measuringHeight = true
        measurementInput = inputFrameHold
        measurement++
    }

    fun finishMeasurement(browser: CefBrowser, height: Int?, applyHeight: (Int) -> Unit) {
        val completedMeasurement = measurement
        val handledInput = measurementInput
        EventQueue.invokeLater {
            if (!autoHeight || completedMeasurement != measurement) return@invokeLater
            if (height != null) {
                val maxHeight = (MaxSurfacePixels / (viewport.width * layoutDensity * layoutDensity)).toInt() - 2
                val fitted = height.coerceAtMost(maxHeight.coerceIn(1, MaxInlineHtmlHeight))
                val displayedHeight = pageFrameSize?.height ?: 0
                val growing = displayedHeight > 0 && fitted > displayedHeight
                val waitForEdge = displayedContentEdge || growing
                if (fitted != viewport.height || pendingHeight != null || waitForEdge) {
                    pendingHeight = PendingHeight(fitted, applyHeight)
                    if (waitForEdge) waitForContentEdge(browser)
                    resizeViewport(browser, viewport.width, fitted)
                } else {
                    applyHeight(fitted)
                }
            }
            if (inputFrameHold === handledInput) clearInputFrameHold()
            measuringHeight = false
            invalidateFrame.invoke(browser)
        }
    }

    fun setAutoHeight(browser: CefBrowser, enabled: Boolean) {
        if (autoHeight == enabled) return
        autoHeight = enabled
        if (!enabled) {
            measurement++
            measuringHeight = false
            pendingHeight = null
            contentEdgeDeadline = 0L
            clearInputFrameHold()
            edgeFallback?.stop()
            resize(browser, layoutSize, layoutDensity, rasterScale)
        }
        invalidateFrame.invoke(browser)
    }

    private fun waitForContentEdge(browser: CefBrowser) {
        contentEdgeDeadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ContentEdgeTimeoutMillis.toLong())
        edgeFallback?.stop()
        edgeFallback = Timer(ContentEdgeTimeoutMillis) {
            contentEdgeDeadline = 0L
            invalidateFrame.invoke(browser)
        }.apply {
            isRepeats = false
            start()
        }
    }

    private fun holdFramesForInput(browser: CefBrowser) {
        if (!autoHeight) return
        // HTMLElement actions can paint at the previous viewport height before their resize report
        // reaches the wrapper. Keep the previous raster until the probe takes over or input settles.
        clearInputFrameHold()
        val timeout = Timer(InputFrameHoldMillis) { event ->
            if (event.source === inputFrameHold) {
                clearInputFrameHold()
                if (!measuringHeight) invalidateFrame.invoke(browser)
            }
        }
        timeout.isRepeats = false
        inputFrameHold = timeout
        timeout.start()
    }

    private fun clearInputFrameHold() {
        inputFrameHold?.stop()
        inputFrameHold = null
    }

    fun close() {
        documentLoaded = false
        clearInputFrameHold()
        edgeFallback?.stop()
    }

    fun resize(browser: CefBrowser, size: IntSize, density: Float, rasterScale: Float) {
        layoutSize = size
        layoutDensity = density
        this.rasterScale = rasterScale
        val width = (size.width / density).roundToInt().coerceAtLeast(1)
        val height = pendingHeight?.height ?: (size.height / density).roundToInt().coerceAtLeast(1)
        resizeViewport(browser, width, height)
    }

    private fun resizeViewport(browser: CefBrowser, width: Int, height: Int) {
        val bounds = Rectangle(0, 0, width, height)
        val safeDensity = sqrt(MaxSurfacePixels.toDouble() / ((width + 1.0) * (height + 1.0)))
        val density = minOf(layoutDensity.toDouble() * rasterScale, safeDensity)
        if (viewport == bounds && scale == density) return
        viewport = bounds
        scale = density
        setSize(bounds.width, bounds.height)
        resize.invoke(browser, bounds.width, bounds.height)
        if (documentLoaded) {
            updateRasterDensity(browser)
            invalidateFrame.invoke(browser)
        }
    }

    private fun updateRasterDensity(browser: CefBrowser) {
        val requested = scale.takeIf { it > layoutDensity }
        if (requested == emulatedDensity) return
        emulatedDensity = requested
        val client = browser.devToolsClient ?: return
        val update = if (requested == null) {
            client.executeDevToolsMethod("Emulation.clearDeviceMetricsOverride")
        } else {
            // Zero dimensions preserve the existing CSS viewport. Only the pixel ratio changes.
            client.executeDevToolsMethod(
                "Emulation.setDeviceMetricsOverride",
                """{"width":0,"height":0,"deviceScaleFactor":$requested,"mobile":false}""",
            )
        }
        update.whenComplete { _, _ ->
            EventQueue.invokeLater { if (documentLoaded && emulatedDensity == requested) invalidateFrame.invoke(browser) }
        }
    }

    fun forwardMouse(browser: CefBrowser, event: MouseEvent, position: Offset, density: Float) {
        val x = (position.x / density).roundToInt()
        val y = (position.y / density).roundToInt()
        if (event is MouseWheelEvent) {
            // JCEF sends integer wheel units to the out-of-process browser.
            val rotation = event.wheelRotation.takeUnless { it == 0 } ?: event.preciseWheelRotation.sign.toInt()
            wheel.invoke(browser, MouseWheelEvent(
                this, event.id, event.`when`, event.modifiersEx, x, y, event.xOnScreen, event.yOnScreen,
                event.clickCount, event.isPopupTrigger, event.scrollType, event.scrollAmount,
                rotation, event.preciseWheelRotation,
            ))
        } else {
            if (event.id == MouseEvent.MOUSE_RELEASED && event.button == MouseEvent.BUTTON1) {
                holdFramesForInput(browser)
            }
            mouse.invoke(browser, MouseEvent(
                this, event.id, event.`when`, event.modifiersEx, x, y, event.xOnScreen, event.yOnScreen,
                event.clickCount, event.isPopupTrigger, event.button,
            ))
        }
    }

    fun forwardKey(browser: CefBrowser, eventId: Int, modifiers: Int, code: Int, character: Char) {
        key.invoke(browser, KeyEvent(this, eventId, System.currentTimeMillis(), modifiers, code, character))
    }

    fun handler(): Any {
        val type = Class.forName("org.cef.handler.CefNativeRenderHandler")
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
            when (method.name) {
                "getViewRect" -> viewport
                "getScreenPoint" -> args[1] as Point
                "getDeviceScaleFactor" -> scale
                "getScreenInfo" -> {
                    (args[1] as CefScreenInfo).Set(scale, ScreenDepth, ChannelDepth, false, viewport, viewport)
                    true
                }
                "onPopupShow" -> if (args[1] == false) {
                    popup.value = null
                } else Unit
                "onPopupSize" -> { popupBounds.value = args[1] as Rectangle }
                "onPaintWithSharedMem" -> renderShared(args)
                "onPaint" -> render(args[1] as Boolean, args[3] as ByteBuffer, args[4] as Int, args[5] as Int)
                "onCursorChange", "startDragging" -> false
                "equals" -> proxy === args[0]
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "Aurora HTML render handler"
                else -> null
            }
        }
    }

    private fun renderShared(args: Array<out Any>) {
        val isPopup = args[1] as Boolean
        val width = args[5] as Int
        val height = args[6] as Int
        if (!documentLoaded || (!isPopup && framesHeld()) || !validFrame(width, height)) return
        val memory = sharedLookup.invoke(sharedCache, args[3] as String, args[4] as Long)
        sharedLock.invoke(memory)
        try {
            val pixels = sharedWrap.invoke(memory, width * height * Int.SIZE_BYTES) as ByteBuffer
            render(isPopup, pixels, width, height)
        } finally {
            sharedUnlock.invoke(memory)
        }
    }

    private fun render(isPopup: Boolean, pixels: ByteBuffer, width: Int, height: Int) {
        if (!documentLoaded || (!isPopup && framesHeld()) || !validFrame(width, height)) return
        if (!isPopup && !matchesViewport(width, height)) return
        val frameMeasurement = measurement
        val frameSize = IntSize(viewport.width, viewport.height)
        val pixelScale = width.toDouble() / frameSize.width
        val stride = width * Int.SIZE_BYTES
        if (!isPopup && hasStamp(pixels, width, 0, HtmlProbePixels, pixelScale)) return
        val measuringContent = autoHeight
        val hasContentEdge = if (!isPopup && measuringContent) {
            // A height probe can invalidate the lower tiles even when the final height stays the same.
            val complete = hasStamp(pixels, width, (height - 1) * stride, HtmlContentEdgePixels, pixelScale)
            if (!complete && waitingForContentEdge()) return
            complete
        } else false
        val bytes = ByteArray(stride * height)
        pixels.duplicate().get(bytes)
        if (!isPopup && measuringContent) roundBottomCorners(bytes, width, height, stride, pixelScale)
        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
        val frame = Image.makeRaster(info, bytes, stride).use { it.toComposeImageBitmap() }
        if (isPopup) {
            popup.value = frame
            return
        }
        val painted = PaintedFrame(frame, frameSize)
        if (!measuringContent) {
            if (autoHeight || !matchesViewport(width, height)) return
            page.value = painted
            return
        }
        EventQueue.invokeLater {
            if (!autoHeight || frameMeasurement != measurement || framesHeld() ||
                !matchesViewport(width, height)
            ) return@invokeLater
            val pending = pendingHeight
            if (!hasContentEdge && waitingForContentEdge()) return@invokeLater
            displayedContentEdge = displayedContentEdge || hasContentEdge
            if (pending == null) {
                page.value = painted
            } else {
                pendingHeight = null
                Snapshot.withMutableSnapshot {
                    page.value = painted
                    pending.apply(pending.height)
                }
            }
        }
    }

    private fun framesHeld(): Boolean = measuringHeight || inputFrameHold != null

    private fun roundBottomCorners(bytes: ByteArray, width: Int, height: Int, stride: Int, pixelScale: Double) {
        // Keep the mask in the bitmap so it also applies when the chat replays a cached frame.
        val maxRadius = minOf(width / 2, height).toDouble()
        val radius = (HbAuroraLayout.ChatSurfaceRadius.value * pixelScale).coerceAtMost(maxRadius)
        val cornerSize = ceil(radius).toInt()
        for (y in 0 until cornerSize) {
            val distance = (radius - y - 0.5).coerceAtLeast(0.0)
            val inset = radius - sqrt(radius * radius - distance * distance)
            val row = (height - 1 - y) * stride
            for (x in 0 until ceil(inset).toInt()) {
                val opacity = (x + 1 - inset).coerceIn(0.0, 1.0)
                val left = row + x * Int.SIZE_BYTES
                val right = row + (width - 1 - x) * Int.SIZE_BYTES
                // The browser supplies premultiplied BGRA, so fade every channel with alpha.
                for (channel in 0 until Int.SIZE_BYTES) {
                    bytes[left + channel] = ((bytes[left + channel].toInt() and 0xff) * opacity).roundToInt().toByte()
                    bytes[right + channel] = ((bytes[right + channel].toInt() and 0xff) * opacity).roundToInt().toByte()
                }
            }
        }
    }

    // A late paint from the probe may follow the frame that already committed its height.
    private fun waitingForContentEdge(): Boolean = contentEdgeDeadline != 0L && System.nanoTime() < contentEdgeDeadline

    private fun matchesViewport(width: Int, height: Int): Boolean =
        matchesViewport(width, height, scale) || matchesViewport(width, height, layoutDensity.toDouble())

    private fun matchesViewport(width: Int, height: Int, density: Double): Boolean =
        abs(width - viewport.width * density) < FrameSizeTolerance &&
            abs(height - viewport.height * density) < FrameSizeTolerance

    private fun hasStamp(pixels: ByteBuffer, width: Int, row: Int, colors: List<Int>, pixelScale: Double): Boolean {
        if (width < (colors.size * pixelScale).roundToInt().coerceAtLeast(colors.size)) return false
        return colors.withIndex().all { (index, rgb) ->
            val offset = row + ((index + 0.5) * pixelScale).toInt() * Int.SIZE_BYTES
            val blue = pixels[offset].toInt() and 0xff
            val green = pixels[offset + 1].toInt() and 0xff
            val red = pixels[offset + 2].toInt() and 0xff
            ((red shl 16) or (green shl 8) or blue) == rgb
        }
    }

    private fun validFrame(width: Int, height: Int): Boolean =
        width > 0 && height > 0 && width.toLong() * height <= MaxSurfacePixels

    private class PendingHeight(val height: Int, val apply: (Int) -> Unit)
    private class PaintedFrame(val bitmap: ImageBitmap, val logicalSize: IntSize)

    private companion object {
        const val MaxSurfacePixels = 16_777_216L
        const val FrameSizeTolerance = 2.0
        const val InputFrameHoldMillis = 90
        const val ContentEdgeTimeoutMillis = 400
        const val ScreenDepth = 24
        const val ChannelDepth = 8

        val resize: Method by lazy { CefBrowser::class.java.getMethod("wasResized", Int::class.java, Int::class.java) }
        val invalidateFrame: Method by lazy { CefBrowser::class.java.getMethod("invalidate") }
        val mouse: Method by lazy { CefBrowser::class.java.getMethod("sendMouseEvent", MouseEvent::class.java) }
        val wheel: Method by lazy { CefBrowser::class.java.getMethod("sendMouseWheelEvent", MouseWheelEvent::class.java) }
        val key: Method by lazy { CefBrowser::class.java.getMethod("sendKeyEvent", KeyEvent::class.java) }
        val sharedType: Class<*> by lazy { Class.forName("com.jetbrains.cef.SharedMemory") }
        val sharedCacheType: Class<*> by lazy { Class.forName("com.jetbrains.cef.SharedMemoryCache") }
        val sharedCache: Any by lazy {
            sharedType.getMethod("loadDynamicLib").invoke(null)
            sharedCacheType.getConstructor().newInstance()
        }
        val sharedLookup: Method by lazy { sharedCacheType.getMethod("get", String::class.java, Long::class.java) }
        val sharedLock: Method by lazy { sharedType.getMethod("lock") }
        val sharedUnlock: Method by lazy { sharedType.getMethod("unlock") }
        val sharedWrap: Method by lazy { sharedType.getMethod("wrap", Int::class.java) }
    }
}
