package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal const val HtmlSandboxHost = "heartbeat-html.invalid"
internal const val HtmlSandboxPath = "/preview"
private const val HtmlSandboxOrigin = "https://$HtmlSandboxHost"
internal const val HtmlSandboxEntry = "$HtmlSandboxOrigin$HtmlSandboxPath"
internal const val HtmlSandboxPolicy = "default-src 'none'; frame-src 'self' about:; " +
    "script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; " +
    "font-src data:; media-src data: blob:; base-uri 'none'; form-action 'none'"

internal const val HtmlHeightReportPrefix = "Heartbeat HTML height: "
internal const val HtmlHeightProbeStarted = "Heartbeat HTML measuring"
internal const val HtmlHeightProbeEnded = "Heartbeat HTML measured"
internal const val MaxInlineHtmlHeight = 8_192

// RGB pixels stamped by the trusted wrapper while it probes a temporary viewport.
internal val HtmlProbePixels = listOf(0xd716bb, 0x34eb72, 0x182ee3)
internal val HtmlContentEdgePixels = listOf(0x395be6, 0xf48231, 0xef26a9)

internal fun htmlSandboxPage(
    source: String,
    initialHeight: Int? = null,
    markProbeFrames: Boolean = false,
    markup: Boolean = false,
    restoredHeight: Int? = null,
    origin: String = HtmlSandboxOrigin,
): String {
    val heightReporter = if (initialHeight != null) htmlHeightReporter(origin) else ""
    val heightRelay = initialHeight?.let { htmlHeightRelay(it, markProbeFrames, restoredHeight) }.orEmpty()
    val scrolling = if (initialHeight != null) " scrolling=\"no\"" else ""
    val inlineStyle = if (initialHeight != null) "<style>html{overflow-anchor:none}</style>" else ""
    val contentEdge = if (initialHeight != null && markProbeFrames) htmlContentEdge() else ""
    val guard = """<meta http-equiv="Content-Security-Policy" content="frame-src 'none'; object-src 'none'">
        $inlineStyle
        <script>
        for (const api of ['RTCPeerConnection', 'webkitRTCPeerConnection', 'WebTransport']) {
            Object.defineProperty(window, api, { value: undefined, writable: false, configurable: false });
        }
        $heightReporter
        $contentEdge
        ${if (markup) htmlMarkupReporter(origin) else ""}
        </script>""".trimIndent()
    val position = HtmlDoctype.find(source)?.range?.last?.plus(1) ?: 0
    val child = source.substring(0, position) + guard + source.substring(position)
    val attribute = child.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")
    return """<!doctype html><html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <meta http-equiv="Content-Security-Policy" content="$HtmlSandboxPolicy">
        $heightRelay
        ${if (markup) HtmlMarkupRelay else ""}
        <style>html,body{margin:0;overflow:hidden}
        iframe{position:fixed;inset:0;width:100vw;height:100vh;border:0;display:block}</style></head>
        <body><iframe title="HTML preview" sandbox="allow-scripts"$scrolling srcdoc="$attribute"></iframe></body></html>""".trimIndent()
}

// An opaque iframe can report dimensions without giving the host access to its DOM.
private fun htmlHeightReporter(origin: String) = """
    document.addEventListener('DOMContentLoaded', () => {
        const root = document.scrollingElement;
        const body = document.body;
        if (!root || !body) return;
        let requested = false;
        let lastWidth = root.clientWidth;
        let lastViewport = root.clientHeight;
        let lastBodyHeight = body.scrollHeight;

        function requestMeasurement() {
            if (requested) return;
            requested = true;
            queueMicrotask(() => {
                requested = false;
                parent.postMessage({ heartbeatMeasure: true }, '*');
            });
        }
        addEventListener('message', event => {
            if (event.source !== parent || event.origin !== '$origin') return;
            if (event.data === 'heartbeat-request-height') {
                requestMeasurement();
                return;
            }
            if (event.data !== 'heartbeat-measure-height' && event.data !== 'heartbeat-check-overflow') return;
            const checkingOverflow = event.data === 'heartbeat-check-overflow';
            requestAnimationFrame(() => {
                const rect = body.getBoundingClientRect();
                const margin = parseFloat(getComputedStyle(body).marginBottom) || 0;
                const bodyBottom = scrollY + Math.max(rect.bottom + margin, rect.top + body.scrollHeight);
                const overflow = root.scrollHeight > root.clientHeight ? root.scrollHeight : 0;
                const height = Math.max(1, Math.ceil(bodyBottom), overflow);
                if (!checkingOverflow) {
                    parent.postMessage({ heartbeatContentHeight: height }, '*');
                } else if (height > root.clientHeight + 1) {
                    parent.postMessage({ heartbeatOverflowHeight: height }, '*');
                }
            });
        });
        const observer = new ResizeObserver(() => {
            const width = root.clientWidth;
            const viewport = root.clientHeight;
            const bodyHeight = body.scrollHeight;
            if (width !== lastWidth || (viewport === lastViewport && bodyHeight !== lastBodyHeight)) {
                requestMeasurement();
            }
            lastWidth = width;
            lastViewport = viewport;
            lastBodyHeight = bodyHeight;
        });
        observer.observe(document.documentElement);
        observer.observe(body);
        new MutationObserver(mutations => {
            const changed = mutations.some(mutation => {
                if (mutation.type === 'attributes') {
                    return mutation.oldValue !== mutation.target.getAttribute(mutation.attributeName);
                }
                if (mutation.type === 'characterData') return mutation.oldValue !== mutation.target.data;
                const [added] = mutation.addedNodes;
                const [removed] = mutation.removedNodes;
                return mutation.addedNodes.length !== 1 || mutation.removedNodes.length !== 1
                    || added.nodeType !== Node.TEXT_NODE || removed.nodeType !== Node.TEXT_NODE
                    || added.data !== removed.data;
            });
            if (changed) requestMeasurement();
        }).observe(body, {
            childList: true, subtree: true, attributes: true, attributeOldValue: true,
            characterData: true, characterDataOldValue: true
        });
        addEventListener('load', requestMeasurement, true);
        document.fonts.ready.then(requestMeasurement);
        requestMeasurement();
    }, { once: true });
""".trimIndent()

private fun htmlHeightRelay(initialHeight: Int, markProbeFrames: Boolean, restoredHeight: Int?): String {
    val probeStamp = if (markProbeFrames) htmlProbeStamp() else ""
    return """
    $probeStamp
    <script>
    let probe = 0;
    let probeQueued = false;
    let correctedOverflow = false;
    let overflowCheckQueued = false;
    let restoreHeight = ${restoredHeight ?: 0};
    let restoreTimer = 0;
    let automaticHeight = true;
    let cancelReveal = () => {};
    const stageGrowth = $markProbeFrames;
    function checkOverflow() {
        if (!automaticHeight || overflowCheckQueued || probe) return;
        overflowCheckQueued = true;
        requestAnimationFrame(() => requestAnimationFrame(() => {
            overflowCheckQueued = false;
            if (automaticHeight && !probe) document.querySelector('iframe')?.contentWindow.postMessage('heartbeat-check-overflow', '*');
        }));
    }
    let heightMode = 0;
    window.heartbeatSetAutoHeight = (enabled, expectedWidth) => {
        const mode = ++heightMode;
        const frame = document.querySelector('iframe');
        if (!frame) return;
        if (enabled) {
            // Measure after Chromium has restored the inline layout and removed the viewer zoom.
            function restoreInline(frames) {
                if (mode !== heightMode) return;
                if (expectedWidth && Math.abs(innerWidth - expectedWidth) > 1 && frames > 0) {
                    requestAnimationFrame(() => restoreInline(frames - 1));
                    return;
                }
                automaticHeight = true;
                frame.setAttribute('scrolling', 'no');
                window.heartbeatMarkup?.({ restoreInline: true });
                frame.contentWindow?.postMessage('heartbeat-request-height', '*');
            }
            requestAnimationFrame(() => restoreInline(12));
        } else {
            automaticHeight = false;
            cancelReveal();
            clearTimeout(probe);
            clearTimeout(restoreTimer);
            probe = 0;
            probeQueued = false;
            restoreTimer = 0;
            restoreHeight = 0;
            frame.removeAttribute('scrolling');
            frame.style.removeProperty('height');
            document.documentElement.classList.remove('height-probe');
        }
    };
    addEventListener('resize', checkOverflow);
    addEventListener('message', event => {
        const frame = document.querySelector('iframe');
        if (!automaticHeight || event.source !== frame?.contentWindow || event.origin !== 'null') return;
        function resume() {
            document.documentElement.classList.remove('height-probe');
            probe = 0;
            if (probeQueued) requestAnimationFrame(() => { if (automaticHeight && !probe) start(); });
            else checkOverflow();
        }
        function publish(height) {
            console.info(height ? '$HtmlHeightReportPrefix' + height : '$HtmlHeightProbeEnded');
        }
        function finish(height) {
            clearTimeout(probe);
            probe = -1;
            if (stageGrowth && height > innerHeight) {
                // Prepare the iframe at its destination height, but keep its raster masked until
                // the browser has also committed the larger outer viewport.
                frame.style.height = Math.min(height, $MaxInlineHtmlHeight) + 'px';
                const previousHeight = innerHeight;
                function reveal() {
                    cancelReveal();
                    frame.style.removeProperty('height');
                    requestAnimationFrame(() => requestAnimationFrame(() => {
                        if (automaticHeight && probe === -1) resume();
                    }));
                }
                function viewportGrew() {
                    if (innerHeight > previousHeight) reveal();
                }
                addEventListener('resize', viewportGrew);
                // A native surface limit can keep the outer viewport at its current size.
                const fallback = setTimeout(reveal, 250);
                cancelReveal = () => {
                    clearTimeout(fallback);
                    removeEventListener('resize', viewportGrew);
                    cancelReveal = () => {};
                };
                publish(height);
            } else {
                frame.style.removeProperty('height');
                document.documentElement.classList.remove('height-probe');
                requestAnimationFrame(() => {
                    if (!automaticHeight || probe !== -1) return;
                    publish(height);
                    resume();
                });
            }
        }
        function start() {
            probeQueued = false;
            correctedOverflow = false;
            // Keep viewport units independent of the height applied to the chat card.
            console.info('$HtmlHeightProbeStarted');
            document.documentElement.classList.add('height-probe');
            frame.style.height = '${initialHeight}px';
            frame.getBoundingClientRect();
            probe = setTimeout(() => finish(0), 250);
            frame.contentWindow.postMessage('heartbeat-measure-height', '*');
        }
        if (event.data?.heartbeatMeasure) {
            if (probe) probeQueued = true;
            else start();
            return;
        }
        const height = event.data?.heartbeatContentHeight;
        if (probe > 0 && Number.isSafeInteger(height) && height > 0) {
            if (height < restoreHeight) {
                // Keep the saved card size while scripts and images rebuild the preview.
                if (!restoreTimer) restoreTimer = setTimeout(() => {
                    restoreHeight = 0;
                    if (probe) probeQueued = true;
                    else start();
                }, $HtmlRestoreHeightGraceMillis);
                finish(0);
                return;
            }
            clearTimeout(restoreTimer);
            restoreHeight = 0;
            finish(height);
        }
        const overflow = event.data?.heartbeatOverflowHeight;
        if (!probe && !probeQueued && !correctedOverflow &&
            Number.isSafeInteger(overflow) && overflow > innerHeight + 1) {
            correctedOverflow = true;
            // The live viewport may lay out more content than the temporary measurement viewport.
            console.info('$HtmlHeightProbeStarted');
            document.documentElement.classList.add('height-probe');
            finish(overflow);
        }
    });
    </script>
""".trimIndent()
}

private fun htmlProbeStamp(): String {
    val colors = HtmlProbePixels.gradientStops()
    return """<style>
        html.height-probe::after {
            content: ""; position: fixed; inset: 0 auto auto 0; z-index: 1;
            width: ${HtmlProbePixels.size}px; height: 1px; pointer-events: none;
            background: linear-gradient(to right, $colors);
        }
        </style>""".trimIndent()
}

// The desktop renderer reads this edge before masking the bottom corners of the frame.
private fun htmlContentEdge() = """
    document.addEventListener('DOMContentLoaded', () => {
        const edge = document.createElement('span');
        edge.setAttribute('aria-hidden', 'true');
        edge.style.cssText = 'all:initial!important;position:fixed!important;left:0!important;bottom:0!important;'
            + 'display:block!important;width:${HtmlContentEdgePixels.size}px!important;height:2px!important;'
            + 'z-index:2147483647!important;pointer-events:none!important;'
            + 'background:linear-gradient(to right, ${HtmlContentEdgePixels.gradientStops()})!important';
        document.documentElement.appendChild(edge);
    }, { once: true });
""".trimIndent()

private fun List<Int>.gradientStops(): String = mapIndexed { index, rgb ->
    val color = rgb.toString(16).padStart(6, '0')
    "#$color ${index}px ${index + 1}px"
}.joinToString()

internal fun htmlReportedHeight(source: String, message: String, entry: String = HtmlSandboxEntry): Int? =
    if (source == entry && message.startsWith(HtmlHeightReportPrefix)) {
        message.removePrefix(HtmlHeightReportPrefix).toIntOrNull()?.takeIf { it > 0 }
    } else null

private const val HtmlRestoreHeightGraceMillis = 600

private val HtmlDoctype = Regex("^\\s*<!doctype\\s+html\\s*>", RegexOption.IGNORE_CASE)

@Composable
internal expect fun AuroraHtmlBrowser(
    source: String,
    modifier: Modifier,
    initialHeight: Int?,
    autoHeight: Boolean,
    markup: HtmlMarkupBrowser,
    runtime: HtmlBrowserRuntime,
    restoredHeight: Int? = null,
)
