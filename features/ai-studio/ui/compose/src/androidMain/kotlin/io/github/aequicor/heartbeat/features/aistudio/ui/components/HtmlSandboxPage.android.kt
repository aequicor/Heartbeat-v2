package io.github.aequicor.heartbeat.features.aistudio.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection.HTTP_FORBIDDEN
import java.net.HttpURLConnection.HTTP_OK

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun AuroraHtmlBrowser(
    source: String,
    modifier: Modifier,
    initialHeight: Int?,
    onContentHeight: ((Int) -> Unit)?,
    onReady: () -> Unit,
    onFailure: () -> Unit,
    markup: HtmlMarkupBrowser?,
    restoredHeight: Int?,
) {
    val ready = rememberUpdatedState(onReady)
    val failed = rememberUpdatedState(onFailure)
    val heightChanged = rememberUpdatedState(onContentHeight)
    val inline = onContentHeight != null
    val page = remember(source, initialHeight, restoredHeight) {
        htmlSandboxPage(source, initialHeight, markup = markup != null, restoredHeight = restoredHeight).encodeToByteArray()
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                if (markup != null) {
                    markup.execute = { evaluateJavascript(it, null) }
                    markup.capture = {
                        if (width <= 0 || height <= 0 || width.toLong() * height > 16_777_216L) null
                        else Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                            draw(Canvas(it))
                        }.asImageBitmap()
                    }
                }
                if (inline || markup != null) {
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                            if (markup != null && consoleMessage.sourceId() == HtmlSandboxEntry &&
                                consoleMessage.message().startsWith(HtmlMarkupReportPrefix)
                            ) {
                                post { markup.receive(consoleMessage.message()) }
                                return true
                            }
                            val height = htmlReportedHeight(consoleMessage.sourceId(), consoleMessage.message())
                                ?: return false
                            post { heightChanged.value?.invoke(height.coerceAtMost(MaxInlineHtmlHeight)) }
                            return true
                        }
                    }
                }
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                settings.domStorageEnabled = false
                settings.setSupportMultipleWindows(false)
                settings.javaScriptCanOpenWindowsAutomatically = false
                setDownloadListener { _, _, _, _, _ -> }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        request.isForMainFrame || request.url.toString() != "about:srcdoc"

                    @Deprecated("Required for WebViews before API 24")
                    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = url != "about:srcdoc"

                    override fun shouldInterceptRequest(
                        view: WebView, request: WebResourceRequest,
                    ): WebResourceResponse? = when {
                        request.url.scheme in setOf("data", "blob") -> null
                        request.isForMainFrame && request.method == "GET" && request.url.toString() == HtmlSandboxEntry ->
                            WebResourceResponse(
                                "text/html", "UTF-8", HTTP_OK, "OK",
                                mapOf(
                                    "Content-Security-Policy" to HtmlSandboxPolicy,
                                    "X-Content-Type-Options" to "nosniff",
                                ),
                                ByteArrayInputStream(page),
                            )
                        else -> WebResourceResponse(
                            "text/plain", "UTF-8", HTTP_FORBIDDEN, "Forbidden", mapOf(),
                            ByteArrayInputStream(byteArrayOf()),
                        )
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        if (url == HtmlSandboxEntry) {
                            if (inline) ready.value() else view.resizeHtmlViewport { ready.value() }
                        }
                    }

                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) failed.value()
                    }

                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        failed.value()
                        return true
                    }
                }
                if (!inline) {
                    addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                        if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) resizeHtmlViewport()
                    }
                }
                loadUrl(HtmlSandboxEntry)
            }
        },
        onRelease = {
            markup?.disconnect()
            it.destroy()
        },
    )
}

private fun WebView.resizeHtmlViewport(afterResize: () -> Unit = {}) {
    if (url != HtmlSandboxEntry || width == 0 || height == 0) {
        afterResize()
        return
    }
    // WebView can lay out the srcdoc while the native view still has zero height.
    evaluateJavascript(
        "document.querySelector('iframe').style.height = window.innerHeight + 'px'",
    ) { afterResize() }
}
