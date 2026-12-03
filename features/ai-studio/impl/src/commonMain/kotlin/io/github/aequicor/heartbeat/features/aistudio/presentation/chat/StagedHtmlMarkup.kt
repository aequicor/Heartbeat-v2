package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.domain.model.HtmlPromptMarkup

internal class StagedHtmlMarkup(
    private val html: File,
    private val markers: List<AiStudioAction.SaveHtmlMarkup.Marker>,
    val png: File?,
) {
    fun files(): List<File> = listOfNotNull(
        html.copy(id = html.openId, catalogSnapshotId = html.storedAttachmentId, deferredReading = false),
        png,
    )

    fun metadata(): HtmlPromptMarkup = HtmlPromptMarkup(
        fileId = html.openId,
        version = html.htmlVersion,
        pngFileId = png?.id,
        markers = markers.map { HtmlPromptMarkup.Marker(it.number, it.selector, it.comment) },
    )
}

internal fun File.htmlMarkupPngName(): String {
    val version = htmlVersion?.let { "-v$it" }.orEmpty()
    return "${name.substringBeforeLast('.').take(100)}$version-markup.png"
}
