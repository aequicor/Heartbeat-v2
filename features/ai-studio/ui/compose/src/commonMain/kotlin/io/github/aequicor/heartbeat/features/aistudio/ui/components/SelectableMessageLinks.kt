package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString

private const val MessageLinkTag = "AuroraMessageUrl"

/** A native clickable span claims mouse down before SelectionContainer can start
 * its drag. Observe the gesture without consuming it and open only on release. */
@Composable
internal fun selectableMessageLinks(
    text: AnnotatedString,
    layout: () -> TextLayoutResult?,
): Pair<AnnotatedString, Modifier> {
    val links = remember(text) { text.getLinkAnnotations(0, text.length).filter { it.item is LinkAnnotation.Url } }
    val special = text.hasStringAnnotations(PromptLinkAnnotation, 0, text.length)
    val native = LocalAuroraReferenceRow.current == null
    if (links.isEmpty() || native || special) return text to Modifier
    val uri = LocalUriHandler.current
    var hovered by remember(text) { mutableStateOf<LinkAnnotation.Url?>(null) }
    val rendered = remember(text) { text.selectableUrls() }
    fun hit(point: Offset): LinkAnnotation.Url? {
        val glyph = layout()?.glyphAt(point) ?: return null
        return links.firstOrNull { glyph in it.start until it.end }?.item as? LinkAnnotation.Url
    }
    val modifier = Modifier.semantics {
        customActions = links.map { link ->
            CustomAccessibilityAction("Открыть ${text.text.substring(link.start, link.end)}") {
                uri.openComposerLink((link.item as LinkAnnotation.Url).url)
                true
            }
        }
    }.observeLinkClicks(text, ::hit, uri::openComposerLink).pointerInput(text) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Exit) hovered = null
                else if (event.type == PointerEventType.Move) hovered = hit(event.changes.first().position)
            }
        }
    }.then(linkHighlight(hovered, links, layout))
    return rendered to modifier
}

// Changing the annotated text during a drag resets Compose's selection.
private fun linkHighlight(
    hovered: LinkAnnotation.Url?,
    links: List<AnnotatedString.Range<LinkAnnotation>>,
    layout: () -> TextLayoutResult?,
): Modifier {
    val range = links.firstOrNull { it.item === hovered } ?: return Modifier
    return Modifier.pointerHoverIcon(PointerIcon.Hand).drawBehind {
        val measured = layout() ?: return@drawBehind
        val color = hovered?.styles?.hoveredStyle?.background ?: return@drawBehind
        if (range.end <= measured.layoutInput.text.length) {
            drawPath(measured.getPathForRange(range.start, range.end), color)
        }
    }
}

private fun Modifier.observeLinkClicks(
    text: AnnotatedString,
    hit: (Offset) -> LinkAnnotation.Url?,
    open: (String) -> Unit,
): Modifier = pointerInput(text) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val target = hit(down.position) ?: return@awaitEachGesture
        if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
        var change = down
        while (change.pressed) {
            change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id }
                ?: return@awaitEachGesture
            if (change.position != down.position) return@awaitEachGesture
        }
        if (change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
            open(target.url)
        }
    }
}

private fun AnnotatedString.selectableUrls(): AnnotatedString = buildAnnotatedString {
    val content = this@selectableUrls
    append(content.mapAnnotations { range ->
        val url = range.item as? LinkAnnotation.Url
        if (url == null) range else AnnotatedString.Range(url.styles?.style ?: SpanStyle(), range.start, range.end)
    })
    for (link in content.getLinkAnnotations(0, content.length)) {
        val url = link.item as? LinkAnnotation.Url ?: continue
        addStringAnnotation(MessageLinkTag, url.url, link.start, link.end)
    }
}

internal fun AnnotatedString.messageLinks() = getStringAnnotations(MessageLinkTag, 0, length)
