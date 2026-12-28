package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent.PromptFile
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent.SendPrompt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.PromptAttachmentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import java.net.URI
import java.nio.file.Path
import kotlin.io.encoding.Base64

private const val MaxEmbeddedAttachmentBytes = 1_048_576
private val PngSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
private val JpegSignature = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte())

private val ImageExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "avif", "heic", "tif", "tiff")

/** Keep task text verbatim and append transport instructions after all numbered attachments. */
internal fun SendPrompt.withImageGuidance(format: PromptMessage.Format, noTools: Boolean): SendPrompt {
    val guidance = promptFiles.imageGuidance(noTools) ?: return this
    return if (format == PromptMessage.Format.Text) copy(promptFiles = promptFiles + PromptFile.Text(guidance))
    else copy(text = "$text\n\n$guidance")
}

/** Some providers accept images in prompts but only text in tool results. Never open a deferred file here. */
internal fun List<PromptFile>.imageGuidance(noTools: Boolean): String? {
    if (none { it.isImageAttachment() }) return null
    val direct = "Inspect images visible in the prompt directly. "
    return if (noTools) {
        direct + "Do not open files or call tools. If an image is unavailable, state that limitation."
    } else {
        direct + "Do not use Read or a viewer on image files. Never return image data from a tool. " +
            "For measurements or deferred images, if file access and tools are already allowed, " +
            "use a read-only script with text-only output. If an image is unavailable, state that limitation."
    }
}

private fun PromptFile.isImageAttachment(): Boolean = when (this) {
    is PromptFile.Image -> true
    is PromptFile.Resource -> content is PromptFile.Resource.Content.Binary && isImageFile(name, mimeType)
    is PromptFile.ResourceLink -> isImageFile(name, mimeType)
    is PromptFile.Text -> false
}

private fun isImageFile(name: String, mimeType: String?): Boolean =
    mimeType?.startsWith("image/", ignoreCase = true) == true ||
        name.substringAfterLast('.', "").lowercase() in ImageExtensions

/** Only user-supplied files from the task composer can accompany the worker's prompt. */
internal fun PromptMessage.taskFiles(
    input: Experiment,
    directory: String,
    embedded: Boolean,
): List<PromptFile> = taskAttachments.map { (id, name) ->
    val text = input.attachments.getValue(id)
    require(!containsSecrets(name) && !containsSecrets(text)) { "Во вложении обнаружены секретные данные." }
    val staged = files[id]
    when {
        staged != null -> PromptFile.ResourceLink(
            uri = Path.of(directory).resolve(staged).toUri().toASCIIString(),
            name = name,
            mimeType = "text/plain",
        )
        embedded -> PromptFile.Resource(
            uri = URI("attachment", null, "/$name", null).toASCIIString(),
            name = name,
            content = PromptFile.Resource.Content.Text(text),
            mimeType = "text/plain",
        )
        else -> PromptFile.Text("$name\n$text")
    }
}

internal fun PromptMessage.assessmentImages(supported: Boolean): List<PromptFile> =
    if (supported) frames.map { PromptFile.Image("image/png", it) } else listOf()

/**
 * Imported files use the same embedded resource and resource link modes as chat.
 * The composer selects deferred reading for large imports before dispatch.
 */
internal suspend fun PromptMessage.promptFiles(
    input: Experiment,
    directory: String,
    embedded: Boolean,
    imagePrompts: Boolean,
    attachments: PromptAttachmentDataSource?,
    connection: AiEngineConnection = AiEngineConnection.ACP,
): List<PromptFile> {
    val result = taskFiles(input, directory, embedded) + attachedFiles.map { attachment ->
        val source = requireNotNull(attachments) { "Вложения недоступны." }
        attachment.toPromptFile(source, embedded, imagePrompts, attachmentDescriptionsInBody)
    }
    for (file in result) {
        if (file is PromptFile.ResourceLink) {
            require(connection == AiEngineConnection.ACP && file.uri.startsWith("file:", ignoreCase = true)) {
                "Агент не может открыть ссылку на «${file.name}»."
            }
        }
    }
    return result
}

private suspend fun PromptAttachment.toPromptFile(
    source: PromptAttachmentDataSource,
    embedded: Boolean,
    imagePrompts: Boolean,
    descriptionInBody: Boolean,
): PromptFile {
    val uri = source.reference(this)
    require(!containsSecrets(name) && !containsSecrets(description.orEmpty())) {
        "Во вложении обнаружены секретные данные."
    }
    if (deferred) {
        return PromptFile.ResourceLink(
            uri = uri,
            name = name,
            mimeType = mimeType,
            sizeBytes = sizeBytes.takeIf { it > 0 },
            description = description,
        )
    }
    val imageAllowed = imagePrompts && mimeType?.startsWith("image/", ignoreCase = true) == true
    require(embedded || imageAllowed) {
        "Агент не поддерживает встроенные вложения. Включите отложенное чтение для «$name»."
    }
    val bytes = source.read(this, MaxEmbeddedAttachmentBytes)
    require(bytes.size <= MaxEmbeddedAttachmentBytes) {
        "Файл «$name» превышает лимит встроенного ресурса. Включите отложенное чтение."
    }
    val image = identifyImageMime(bytes)
    val text = if (image == null) {
        runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }
            .getOrNull()?.takeUnless { '\u0000' in it }
    } else null
    if (text != null) require(!containsSecrets(name) && !containsSecrets(text)) {
        "Во вложении обнаружены секретные данные."
    }
    val content = if (text != null) {
        PromptFile.Resource.Content.Text(text)
    } else {
        PromptFile.Resource.Content.Binary(Base64.encode(bytes))
    }
    val mime = image ?: mimeType?.takeIf(String::isNotBlank)
        ?: if (text != null) "text/plain" else "application/octet-stream"
    return PromptFile.Resource(
        uri = uri,
        name = name,
        content = content,
        mimeType = mime,
        // ACP converts this field to an extra YAML paragraph for embedded resources only.
        description = description.takeUnless { descriptionInBody },
    )
}

internal fun identifyImageMime(bytes: ByteArray): String? = when {
    bytes.startsWith(PngSignature) -> "image/png"
    bytes.startsWith(JpegSignature) -> "image/jpeg"
    bytes.startsWithAscii("GIF87a") || bytes.startsWithAscii("GIF89a") -> "image/gif"
    bytes.startsWithAscii("RIFF") && bytes.startsWithAscii("WEBP", offset = 8) -> "image/webp"
    else -> null
}

private fun ByteArray.startsWith(signature: ByteArray): Boolean =
    size >= signature.size && signature.indices.all { this[it] == signature[it] }

private fun ByteArray.startsWithAscii(value: String, offset: Int = 0): Boolean =
    size >= offset + value.length && value.indices.all { this[offset + it] == value[it].code.toByte() }
