package io.github.aequicor.heartbeat.features.aistudio.domain.usecase

import io.github.aequicor.heartbeat.features.aistudio.domain.model.HtmlPromptMarkup
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SentAttachmentMetadata
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

internal fun String.withHtmlMarkupYaml(
    markup: List<HtmlPromptMarkup>,
    attachments: List<SentAttachmentMetadata>,
): String {
    if (markup.isEmpty()) return this
    val byId = attachments.associateBy(SentAttachmentMetadata::fileId)
    // JSON flow collections are also YAML. Quoted values keep selectors and comments inside their fields.
    val items = buildJsonArray {
        for (item in markup) {
            val html = byId[item.fileId] ?: continue
            addJsonObject {
                put("file", html.name)
                put("file_id", html.fileId)
                item.version?.let { put("version", it) }
                item.pngFileId?.let(byId::get)?.let { png ->
                    put("png", png.name)
                    put("png_file_id", png.fileId)
                }
                putJsonArray("markers") {
                    for (marker in item.markers) {
                        addJsonObject {
                            put("number", marker.number)
                            put("selector", marker.selector)
                            put("comment", marker.comment)
                        }
                    }
                }
            }
        }
    }
    if (items.isEmpty()) return this
    val document = "---\nhtml_markup: $items"
    return if (isBlank()) document else "$this\n\n$document"
}
