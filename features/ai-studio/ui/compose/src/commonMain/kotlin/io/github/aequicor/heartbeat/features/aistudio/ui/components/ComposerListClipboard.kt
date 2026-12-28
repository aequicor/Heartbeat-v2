package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString

private const val ListMarkerTag = "AuroraListMarker"
private const val ListBodyTag = "AuroraListBody"

internal fun ComposerListItem.sourcePrefix() = quote + indent + marker + space + task

internal fun listMarkerText(label: String, row: ComposerListItem?): AnnotatedString = buildAnnotatedString {
    append(label)
    if (row != null) addReferenceOffsets(row.start, row.content, 0, length)
    val raw = row?.sourcePrefix() ?: "$label "
    addStringAnnotation(ListMarkerTag, "${row?.line}:$raw", 0, length)
}

internal fun AnnotatedString.withListBody(row: ComposerListItem?): AnnotatedString {
    if (row == null || isEmpty()) return this
    return buildAnnotatedString {
        append(this@withListBody)
        // A partial word to the right of the first letter must not inherit its prefix.
        addStringAnnotation(ListBodyTag, "$length:${row.line}:${row.sourcePrefix()}", 0, 1)
    }
}

// Marker and content are independent selectable nodes. Join them once, including
// when a drag begins on the first letter and misses the marker column.
internal fun List<AnnotatedString>.listClipboardParts(): List<AnnotatedString> = buildList {
    var pending: String? = null
    for (part in this@listClipboardParts) {
        val marker = part.getStringAnnotations(ListMarkerTag, 0, part.length).firstOrNull()?.item
        val body = part.getStringAnnotations(ListBodyTag, 0, part.length).firstOrNull()?.item
        if (marker != null) {
            pending = marker
            add(AnnotatedString(marker.substringAfter(':')))
        } else {
            val key = body?.substringAfter(':')
            val complete = body?.substringBefore(':')?.toIntOrNull() == part.length
            if (pending != null && (pending == key || pending.startsWith("null:"))) {
                set(lastIndex, last() + part)
            } else if (key != null && (complete || isNotEmpty())) {
                add(AnnotatedString(key.substringAfter(':')) + part)
            } else add(part)
            pending = null
        }
    }
}
