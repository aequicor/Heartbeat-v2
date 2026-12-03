package io.github.aequicor.heartbeat.features.aistudio.domain.model

internal data class HtmlAttachmentVersion(val artifactId: String, val number: Long, val evicted: Boolean)

internal const val HtmlAttachmentMimeType = "text/html"

internal fun isHtmlAttachment(name: String, mimeType: String?): Boolean =
    mimeType?.substringBefore(';')?.trim().equals(HtmlAttachmentMimeType, ignoreCase = true) ||
        name.substringAfterLast('.', "").lowercase() in setOf("html", "htm")
