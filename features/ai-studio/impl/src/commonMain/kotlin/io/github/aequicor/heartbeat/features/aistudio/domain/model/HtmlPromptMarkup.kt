package io.github.aequicor.heartbeat.features.aistudio.domain.model

internal data class HtmlPromptMarkup(
    val fileId: String,
    val version: Long?,
    val pngFileId: String?,
    val markers: List<Marker>,
) {
    data class Marker(val number: Int, val selector: String, val comment: String)
}
