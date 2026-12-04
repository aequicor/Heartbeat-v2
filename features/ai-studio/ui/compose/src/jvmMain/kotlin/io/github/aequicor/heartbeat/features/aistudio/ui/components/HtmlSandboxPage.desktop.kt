package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.awt.LocalAwtWindow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import java.awt.EventQueue
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.util.UUID
import javax.swing.SwingUtilities
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.cef.CefClient
import org.cef.CefSettings.LogSeverity
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.callback.CefCallback
import org.cef.handler.CefDisplayHandlerAdapter
import org.cef.handler.CefLifeSpanHandlerAdapter
import org.cef.handler.CefLoadHandler.ErrorCode
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefRequestHandler.TerminationStatus
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefResourceHandlerAdapter
import org.cef.handler.CefResourceRequestHandlerAdapter
import org.cef.misc.BoolRef
import org.cef.misc.IntRef
import org.cef.misc.StringRef
import org.cef.network.CefRequest
import org.cef.network.CefResponse

internal actual val supportsNativeHtmlZoom: Boolean = true

@Composable
internal actual fun AuroraHtmlBrowser(
    source: String,
    modifier: Modifier,
    initialHeight: Int?,
    autoHeight: Boolean,
    markup: HtmlMarkupBrowser,
    runtime: HtmlBrowserRuntime,
    restoredHeight: Int?,
) {
    LaunchedEffect(source, runtime) {
        if (runtime.nativePage != null) return@LaunchedEffect
        try {
            val application = withContext(Dispatchers.IO) { JetBrainsDiagramBrowser.start() }
            if (runtime.nativePage != null) return@LaunchedEffect
            // Chromium stores zoom by host. Each live page needs its own synthetic origin.
            val origin = "https://${UUID.randomUUID()}.$HtmlSandboxHost"
            val entry = "$origin$HtmlSandboxPath"
            val page = htmlSandboxPage(
                source, initialHeight, markProbeFrames = initialHeight != null,
                markup = true, restoredHeight = restoredHeight, origin = origin,
            )
            val session = HtmlBrowserSession(
                application.createClient(), entry, page,
                if (initialHeight != null) ({ height: Int -> runtime.onContentHeight?.invoke(height) }) else null,
                { runtime.onFailure() }, markup,
            )
            runtime.closePage = {
                markup.disconnect()
                session.close()
            }
            markup.execute = { code -> session.browser.executeJavaScript(code, entry, 0) }
            markup.capture = { session.surface.currentPageFrame }
            runtime.nativePage = session
            session.browser.createImmediately()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: LinkageError) {
            runtime.onFailure()
        } catch (_: Exception) {
            runtime.onFailure()
        }
    }
    val open = runtime.nativePage as? HtmlBrowserSession ?: return
    LaunchedEffect(open) {
        snapshotFlow { open.surface.pageFrame }.first { it != null }
        runtime.ready = true
    }
    HtmlBrowserCanvas(open, modifier, autoHeight)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HtmlBrowserCanvas(open: HtmlBrowserSession, modifier: Modifier, inline: Boolean) {
    val focus = remember { FocusRequester() }
    val density = LocalDensity.current.density
    val rasterScale = LocalHtmlRasterScale.current
    val pageZoom = LocalHtmlPageZoom.current
    val surface = open.surface
    val browser = open.browser
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val requestedDensity by rememberUpdatedState(density)
    val requestedRasterScale by rememberUpdatedState(rasterScale)
    val requestedPageZoom by rememberUpdatedState(pageZoom)
    val documentReady = open.documentReady
    LaunchedEffect(open, inline, documentReady) {
        snapshotFlow { HtmlBrowserLayout(canvasSize, requestedDensity, requestedRasterScale, requestedPageZoom) }
            .conflate()
            .collect { (size, pixelDensity, raster, zoom) ->
                if (size == IntSize.Zero) return@collect
                if (documentReady && !inline) open.setAutoHeight(false)
                if (documentReady) open.setPageZoom(zoom)
                surface.resize(browser, size, pixelDensity, raster)
                if (documentReady && inline) open.setAutoHeight(true, (size.width / pixelDensity).roundToInt())
                // Send updates throughout a pinch and keep only the newest viewport between renders.
                if (documentReady && !inline) delay(HtmlViewerUpdateIntervalMillis)
            }
    }
    val window = LocalAwtWindow.current
    val focused = remember(open) { mutableStateOf(false) }
    DisposableEffect(open, window) {
        // Edit shortcuts belong to the focused HTML field before Swing or Compose can handle them.
        val manager = KeyboardFocusManager.getCurrentKeyboardFocusManager()
        val dispatcher = KeyEventDispatcher { event ->
            window != null && manager.focusedWindow === window && focused.value &&
                SwingUtilities.isDescendingFrom(event.component, window) &&
                browser.handleHtmlEditShortcut(
                    event.keyCode.takeUnless { it == KeyEvent.VK_UNDEFINED } ?: event.extendedKeyCode,
                    event.keyChar.code,
                    event.modifiersEx,
                    event.id,
                )
        }
        if (window != null) manager.addKeyEventDispatcher(dispatcher)
        onDispose { if (window != null) manager.removeKeyEventDispatcher(dispatcher) }
    }
    Canvas(
        modifier.clipToBounds().onSizeChanged { canvasSize = it }
            .focusRequester(focus)
            .onFocusChanged {
                focused.value = it.isFocused
                browser.setFocus(it.isFocused)
            }
            .onPreviewKeyEvent { event ->
                browser.handleHtmlEditShortcut(
                    event.key.nativeKeyCode, event.utf16CodePoint, event.awtModifiers(), event.awtEventId(),
                )
            }
            .onKeyEvent { event ->
                if (event.key == Key.Escape) return@onKeyEvent false
                val id = event.awtEventId()
                val character = event.utf16CodePoint.toChar()
                if (id == KeyEvent.KEY_TYPED && character == KeyEvent.CHAR_UNDEFINED) return@onKeyEvent false
                val code = if (id == KeyEvent.KEY_TYPED) KeyEvent.VK_UNDEFINED else event.key.nativeKeyCode
                surface.forwardKey(browser, id, event.awtModifiers(), code, character)
                true
            }
            .focusable()
            .pointerInput(open, inline, density) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { !it.isConsumed } ?: continue
                        if (event.type == PointerEventType.Scroll || event.type == PointerEventType.PanMove) {
                            if (!inline) {
                                val delta = if (event.type == PointerEventType.PanMove) {
                                    pointer.panOffset / density
                                } else {
                                    pointer.scrollDelta * HtmlWheelPixelsPerUnit
                                }
                                if (delta != Offset.Zero) {
                                    open.scrollAt(pointer.position / (density * requestedPageZoom), delta)
                                    pointer.consume()
                                }
                            }
                            continue
                        }
                        val mouse = event.nativeEvent as? MouseEvent ?: continue
                        if (event.type == PointerEventType.Press) focus.requestFocus()
                        surface.forwardMouse(browser, mouse, pointer.position, density)
                        if (event.type == PointerEventType.Press || event.type == PointerEventType.Release ||
                            mouse.id == MouseEvent.MOUSE_DRAGGED
                        ) pointer.consume()
                    }
                }
            },
    ) {
        surface.frameForDisplay(inline)?.let { frame ->
            val width = frame.logicalSize.width * density
            val height = frame.logicalSize.height * density
            // The shared browser can still show a frame from the other viewport during the handover.
            val fit = minOf(size.width / width, size.height / height).let { if (inline) minOf(it, 1f) else it }
            val target = IntSize((width * fit).roundToInt(), (height * fit).roundToInt())
            if (target.width > 0 && target.height > 0) drawImage(frame.bitmap, dstSize = target)
        }
        surface.popupFrame?.let {
            val position = surface.popupPosition
            val popupSize = surface.popupSize
            if (popupSize.width > 0 && popupSize.height > 0) {
                drawImage(
                    it, dstOffset = IntOffset((position.x * density).roundToInt(), (position.y * density).roundToInt()),
                    dstSize = IntSize((popupSize.width * density).roundToInt(), (popupSize.height * density).roundToInt()),
                )
            }
        }
    }
}

private fun ComposeKeyEvent.awtEventId(): Int = when (type) {
    KeyEventType.KeyDown -> KeyEvent.KEY_PRESSED
    KeyEventType.KeyUp -> KeyEvent.KEY_RELEASED
    else -> KeyEvent.KEY_TYPED
}

private fun ComposeKeyEvent.awtModifiers(): Int =
    (if (isShiftPressed) InputEvent.SHIFT_DOWN_MASK else 0) or
        (if (isCtrlPressed) InputEvent.CTRL_DOWN_MASK else 0) or
        (if (isAltPressed) InputEvent.ALT_DOWN_MASK else 0) or
        (if (isMetaPressed) InputEvent.META_DOWN_MASK else 0)

private fun CefBrowser.handleHtmlEditShortcut(keyCode: Int, character: Int, modifiers: Int, eventId: Int): Boolean {
    val shortcut = modifiers and (InputEvent.CTRL_DOWN_MASK or InputEvent.META_DOWN_MASK)
    if (shortcut != InputEvent.CTRL_DOWN_MASK && shortcut != InputEvent.META_DOWN_MASK) return false
    if (modifiers and (InputEvent.ALT_DOWN_MASK or InputEvent.ALT_GRAPH_DOWN_MASK) != 0) return false
    val shifted = modifiers and InputEvent.SHIFT_DOWN_MASK != 0
    val key = HtmlEditKeys[keyCode] ?: HtmlEditKeys[KeyEvent.getExtendedKeyCodeForChar(character)]
        ?: (character + KeyEvent.VK_A - 1).takeIf { character in 1..26 }
    val command = when (key) {
        KeyEvent.VK_Z -> if (shifted) CefFrame::redo else CefFrame::undo
        KeyEvent.VK_Y -> CefFrame::redo.takeUnless { shifted }
        KeyEvent.VK_A -> CefFrame::selectAll.takeUnless { shifted }
        KeyEvent.VK_C -> CefFrame::copy.takeUnless { shifted }
        KeyEvent.VK_V -> CefFrame::paste.takeUnless { shifted }
        KeyEvent.VK_X -> CefFrame::cut.takeUnless { shifted }
        else -> null
    } ?: return false
    if (eventId != KeyEvent.KEY_PRESSED) return true
    val frame = focusedFrame ?: return false
    try {
        if (frame.url != "about:srcdoc" || !frame.isValid) return false
        command(frame)
        return true
    } finally {
        frame.dispose()
    }
}

private val HtmlEditKeys = listOf(
    KeyEvent.VK_A to 'ф',
    KeyEvent.VK_C to 'с',
    KeyEvent.VK_V to 'м',
    KeyEvent.VK_X to 'ч',
    KeyEvent.VK_Y to 'н',
    KeyEvent.VK_Z to 'я',
).flatMap { (key, russian) -> listOf(key to key, KeyEvent.getExtendedKeyCodeForChar(russian.code) to key) }.toMap()

private class HtmlBrowserSession(
    private val client: CefClient,
    private val entry: String,
    page: String,
    onContentHeight: ((Int) -> Unit)?,
    onFailure: () -> Unit,
    private val markup: HtmlMarkupBrowser?,
) {

    private val payload = page.encodeToByteArray()
    private var pageZoom = 1f
    val surface = HtmlBrowserSurface(inline = onContentHeight != null)
    val browser: CefBrowser
    var documentReady by mutableStateOf(false)
        private set

    fun scrollAt(position: Offset, delta: Offset) {
        markup?.scrollAt(position, delta)
    }

    fun setPageZoom(zoom: Float) {
        if (zoom == pageZoom) return
        pageZoom = zoom
        browser.setZoomLevel(ln(zoom.toDouble()) / ln(ChromiumZoomStep))
    }

    fun setAutoHeight(enabled: Boolean, expectedWidth: Int = 0) {
        if (surface.autoHeight == enabled) return
        surface.setAutoHeight(browser, enabled)
        browser.executeJavaScript("window.heartbeatSetAutoHeight?.($enabled, $expectedWidth)", entry, 0)
    }

    init {
        try {
            if (onContentHeight != null || markup != null) {
                client.addDisplayHandler(object : CefDisplayHandlerAdapter() {
                    override fun onConsoleMessage(
                        browser: CefBrowser, level: LogSeverity, message: String, source: String, line: Int,
                    ): Boolean {
                        if (source != entry) return false
                        if (markup != null && message.startsWith(HtmlMarkupReportPrefix)) {
                            EventQueue.invokeLater { markup.receive(message) }
                            return true
                        }
                        if (onContentHeight == null || !surface.autoHeight) return false
                        if (message == HtmlHeightProbeStarted) {
                            surface.startMeasurement()
                            return true
                        }
                        val height = htmlReportedHeight(source, message, entry)
                        if (height == null && message != HtmlHeightProbeEnded) return false
                        surface.finishMeasurement(browser, height, onContentHeight)
                        return true
                    }
                })
            }
            client.addRequestHandler(HtmlBrowserRequests(entry, payload, onFailure))
            client.addLifeSpanHandler(object : CefLifeSpanHandlerAdapter() {
                override fun onAfterCreated(browser: CefBrowser) {
                    browser.setWindowlessFrameRate(HtmlBrowserFrameRate)
                }

                override fun onBeforePopup(
                    browser: CefBrowser, frame: CefFrame, targetUrl: String, targetFrameName: String,
                ): Boolean = true
            })
            client.addLoadHandler(object : CefLoadHandlerAdapter() {
                override fun onLoadEnd(browser: CefBrowser, frame: CefFrame, httpStatusCode: Int) {
                    if (frame.isMain && frame.url == entry) {
                        EventQueue.invokeLater {
                            if (httpStatusCode == 200) {
                                surface.documentLoaded(browser)
                                documentReady = true
                            } else onFailure()
                        }
                    }
                }

                override fun onLoadError(
                    browser: CefBrowser, frame: CefFrame, errorCode: ErrorCode, errorText: String, failedUrl: String,
                ) {
                    if (frame.isMain && failedUrl == entry) EventQueue.invokeLater(onFailure)
                }
            })
            browser = JetBrainsDiagramBrowser.create(client, entry, surface.handler(), surface)
        } catch (failure: Throwable) {
            client.dispose()
            throw failure
        }
    }

    fun close() {
        surface.close()
        browser.close(true)
        client.dispose()
    }
}

private data class HtmlBrowserLayout(val size: IntSize, val density: Float, val raster: Float, val zoom: Float)

private const val ChromiumZoomStep = 1.2
private const val HtmlBrowserFrameRate = 60
private const val HtmlViewerUpdateIntervalMillis = 16L
private const val HtmlWheelPixelsPerUnit = 24f

private class HtmlBrowserRequests(
    private val entry: String,
    private val page: ByteArray,
    private val onFailure: () -> Unit,
) : CefRequestHandlerAdapter() {

    override fun onBeforeBrowse(
        browser: CefBrowser, frame: CefFrame, request: CefRequest, userGesture: Boolean, isRedirect: Boolean,
    ): Boolean = isRedirect || request.url != if (frame.isMain) entry else "about:srcdoc"

    override fun getResourceRequestHandler(
        browser: CefBrowser,
        frame: CefFrame?,
        request: CefRequest,
        isNavigation: Boolean,
        isDownload: Boolean,
        requestInitiator: String,
        disableDefaultHandling: BoolRef,
    ): CefResourceRequestHandlerAdapter? {
        if (!isDownload && (request.url.startsWith("data:") || request.url.startsWith("blob:"))) return null
        disableDefaultHandling.set(true)
        val document = request.url == entry && request.method == "GET" && isNavigation && !isDownload
        return object : CefResourceRequestHandlerAdapter() {
            override fun getResourceHandler(browser: CefBrowser, frame: CefFrame?, request: CefRequest) =
                HtmlBrowserResource(page.takeIf { document })
        }
    }

    override fun onRenderProcessTerminated(
        browser: CefBrowser, status: TerminationStatus, errorCode: Int, errorString: String,
    ) {
        EventQueue.invokeLater(onFailure)
    }
}

private class HtmlBrowserResource(private val bytes: ByteArray?) : CefResourceHandlerAdapter() {

    private var offset = 0

    override fun processRequest(request: CefRequest, callback: CefCallback): Boolean {
        callback.Continue()
        return true
    }

    override fun getResponseHeaders(response: CefResponse, responseLength: IntRef, redirectUrl: StringRef) {
        response.setStatus(if (bytes == null) 403 else 200)
        response.setMimeType(if (bytes == null) "text/plain" else "text/html")
        response.setHeaderByName("Content-Security-Policy", HtmlSandboxPolicy, true)
        response.setHeaderByName("X-Content-Type-Options", "nosniff", true)
        responseLength.set(bytes?.size ?: 0)
    }

    override fun readResponse(dataOut: ByteArray, bytesToRead: Int, bytesRead: IntRef, callback: CefCallback): Boolean {
        val data = bytes ?: return false
        val length = minOf(data.size - offset, bytesToRead)
        data.copyInto(dataOut, endIndex = offset + length, startIndex = offset)
        offset += length
        bytesRead.set(length)
        return length > 0
    }
}
