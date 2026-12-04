package io.github.aequicor.heartbeat.features.aistudio.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection.HTTP_FORBIDDEN
import java.net.HttpURLConnection.HTTP_OK

internal actual val supportsNativeHtmlZoom: Boolean = false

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
    val payload = remember(source, initialHeight, restoredHeight) {
        htmlSandboxPage(source, initialHeight, markup = true, restoredHeight = restoredHeight).encodeToByteArray()
    }
    AndroidView(
        modifier = modifier,
        factory = { FrameLayout(it) },
        update = { container ->
            val web = runtime.nativePage as? WebView ?: createHtmlWebView(container.context, payload, markup, runtime)
            if (web.parent !== container) {
                (web.parent as? ViewGroup)?.removeView(web)
                container.addView(web, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                ))
            }
            if (runtime.ready) {
                web.evaluateJavascript("window.heartbeatSetAutoHeight?.($autoHeight)") {
                    if (runtime.onContentHeight == null) web.resizeHtmlViewport()
                }
            }
        },
        onRelease = { it.removeAllViews() },
    )
}

@SuppressLint("SetJavaScriptEnabled")
private fun createHtmlWebView(
    context: Context,
    page: ByteArray,
    markup: HtmlMarkupBrowser,
    runtime: HtmlBrowserRuntime,
): WebView = WebView(context).apply {
    runtime.nativePage = this
    runtime.closePage = {
        markup.disconnect()
        (parent as? ViewGroup)?.removeView(this)
        destroy()
    }
    markup.execute = { evaluateJavascript(it, null) }
    markup.capture = this::captureHtmlFrame
    webChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
            if (consoleMessage.sourceId() == HtmlSandboxEntry &&
                consoleMessage.message().startsWith(HtmlMarkupReportPrefix)
            ) {
                post { markup.receive(consoleMessage.message()) }
                return true
            }
            val height = htmlReportedHeight(consoleMessage.sourceId(), consoleMessage.message()) ?: return false
            post { runtime.onContentHeight?.invoke(height.coerceAtMost(MaxInlineHtmlHeight)) }
            return true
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
            if (url != HtmlSandboxEntry) return
            postVisualStateCallback(0L, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    if (runtime.nativePage === view) runtime.ready = true
                }
            })
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) runtime.onFailure()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            runtime.onFailure()
            return true
        }
    }
    addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
        if (runtime.onContentHeight == null &&
            (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)
        ) {
            resizeHtmlViewport()
        }
    }
    loadUrl(HtmlSandboxEntry)
}

private fun WebView.captureHtmlFrame(): ImageBitmap? =
    if (width <= 0 || height <= 0 || width.toLong() * height > 16_777_216L) null
    else Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }.asImageBitmap()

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
