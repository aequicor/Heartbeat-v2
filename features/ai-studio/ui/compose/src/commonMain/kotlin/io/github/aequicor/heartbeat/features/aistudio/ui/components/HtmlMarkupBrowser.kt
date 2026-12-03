package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val HtmlMarkupReportPrefix = "Heartbeat HTML markup: "

internal class HtmlMarkupBrowser {

    var execute: ((String) -> Unit)? = null
    var capture: (() -> ImageBitmap?)? = null
    var onTargets: (List<HtmlMarkupTarget>) -> Unit = {}
    var onBounds: (Map<String, HtmlMarkupTarget>) -> Unit = {}
    private var pickId = 0
    private var boundsId = 0

    fun pick(point: Offset) {
        if (!point.x.isFinite() || !point.y.isFinite()) return
        execute?.invoke("window.heartbeatMarkup({pick: ${++pickId}, x: ${point.x}, y: ${point.y}})")
    }

    fun resolve(selectors: List<String>) {
        if (selectors.isEmpty()) return
        val encoded = Json.encodeToString(selectors.take(64))
        execute?.invoke("window.heartbeatMarkup({resolve: ${++boundsId}, selectors: $encoded})")
    }

    fun receive(message: String) {
        if (!message.startsWith(HtmlMarkupReportPrefix) || message.length > 64_000) return
        val report = try {
            Json.decodeFromString<HtmlMarkupReport>(message.removePrefix(HtmlMarkupReportPrefix))
        } catch (_: IllegalArgumentException) {
            return
        }
        val targets = report.targets.take(64).filter(HtmlMarkupTarget::valid)
        when {
            report.pick == pickId && pickId > 0 -> onTargets(targets)
            report.resolve == boundsId && boundsId > 0 -> onBounds(targets.associateBy(HtmlMarkupTarget::selector))
        }
    }

    fun disconnect() {
        execute = null
        capture = null
        invalidateTargets()
    }

    fun invalidateTargets() {
        pickId++
        boundsId++
    }
}

@Serializable
internal data class HtmlMarkupTarget(
    val selector: String,
    val label: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {

    val bounds get() = Rect(left, top, right, bottom)

    fun valid(): Boolean = selector.length in 1..512 && label.length in 1..160 &&
        listOf(left, top, right, bottom).all { it.isFinite() && it in -1_000_000f..1_000_000f } &&
        right > left && bottom > top
}

@Serializable
private data class HtmlMarkupReport(
    val pick: Int? = null,
    val resolve: Int? = null,
    val targets: List<HtmlMarkupTarget> = emptyList(),
)

internal val HtmlMarkupRelay = """
    <script>
    window.heartbeatMarkup = command => {
        document.querySelector('iframe')?.contentWindow.postMessage({ heartbeatMarkup: command }, '*');
    };
    addEventListener('message', event => {
        if (event.origin !== 'null' || event.source !== document.querySelector('iframe')?.contentWindow) return;
        const report = event.data?.heartbeatMarkupResult;
        if (!report || !Array.isArray(report.targets) || report.targets.length > 64) return;
        const targets = report.targets.flatMap(target => {
            if (!target || typeof target.label !== 'string' || typeof target.selector !== 'string') return [];
            const { left, top, right, bottom } = target;
            if (![left, top, right, bottom].every(Number.isFinite)) return [];
            return [{ selector: target.selector.slice(0, 512), label: target.label.slice(0, 160), left, top, right, bottom }];
        });
        console.info('$HtmlMarkupReportPrefix' + JSON.stringify({
            pick: Number.isSafeInteger(report.pick) ? report.pick : null,
            resolve: Number.isSafeInteger(report.resolve) ? report.resolve : null,
            targets
        }));
    });
    </script>
""".trimIndent()

internal val HtmlMarkupReporter = """
    (() => {
        function describe(element, selector) {
            if (getComputedStyle(element).visibility !== 'visible') return null;
            const { left, top, right, bottom } = element.getBoundingClientRect();
            if (right <= left || bottom <= top || right <= 0 || bottom <= 0 || left >= innerWidth || top >= innerHeight) return null;
            const name = element.getAttribute('aria-label') || element.getAttribute('title') ||
                Array.from(element.childNodes).find(node => node.nodeType === Node.TEXT_NODE && node.textContent.trim())?.textContent;
            const tag = element.localName + (element.id ? '#' + element.id : '');
            return { selector, label: (name?.trim() ? name.trim().slice(0, 105) + ' · ' + tag : tag).slice(0, 160),
                left, top, right, bottom };
        }
        function path(element) {
            if (element.id) {
                const selector = '#' + CSS.escape(element.id);
                if (document.querySelectorAll(selector).length === 1) return selector;
            }
            const positions = [];
            for (let node = element; node.parentElement; node = node.parentElement) {
                const position = Array.prototype.indexOf.call(node.parentElement.children, node) + 1;
                positions.unshift(CSS.escape(node.localName) + ':nth-child(' + position + ')');
            }
            return ['html', ...positions].join(' > ');
        }
        function elementsAt(x, y) {
            const stack = new Set(document.elementsFromPoint(x, y));
            // Modal top layers and pointer-events can exclude covered elements from hit testing.
            const all = Array.from(document.body?.querySelectorAll('*') || []).slice(0, 6000);
            for (let i = all.length - 1; i >= 0 && stack.size < 40; i--) {
                const element = all[i];
                const { left, right, top, bottom } = element.getBoundingClientRect();
                if (left <= x && x < right && top <= y && y < bottom) stack.add(element);
            }
            return Array.from(stack).filter(element => element !== document.documentElement && element !== document.body);
        }
        addEventListener('message', event => {
            if (event.source !== parent || event.origin !== 'https://heartbeat-html.invalid') return;
            const command = event.data?.heartbeatMarkup;
            if (!command) return;
            let targets;
            if (Number.isSafeInteger(command.pick) && Number.isFinite(command.x) && Number.isFinite(command.y)) {
                targets = elementsAt(command.x, command.y).map(element => describe(element, path(element)))
                    .filter(Boolean).slice(0, 24);
            } else if (Number.isSafeInteger(command.resolve) && Array.isArray(command.selectors)) {
                targets = command.selectors.slice(0, 64).map(selector => {
                    if (typeof selector !== 'string' || selector.length > 512) return null;
                    try {
                        const element = document.querySelector(selector);
                        return element && describe(element, selector);
                    } catch (_) { return null; }
                });
            } else return;
            parent.postMessage({ heartbeatMarkupResult: {
                pick: command.pick, resolve: command.resolve, targets: targets.filter(Boolean)
            } }, '*');
        });
    })();
""".trimIndent()
