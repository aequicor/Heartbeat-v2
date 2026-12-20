package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.PromptAttachmentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import java.nio.file.Files
import java.nio.file.Path
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal class PromptAttachmentDataSourceImpl(
    dataDirectory: String,
    private val ioDispatcher: CoroutineDispatcher,
) : PromptAttachmentDataSource {

    private val attachments = Path.of(dataDirectory).toAbsolutePath().normalize().resolve("attachments").normalize()

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun read(attachment: PromptAttachment, maxBytes: Int): ByteArray =
        withContext(ioDispatcher) {
            val file = path(attachment)
            val limit = maxBytes.toLong() + 1L
            Files.newInputStream(file).use { it.readNBytes(limit.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) }
        }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun reference(attachment: PromptAttachment): String = withContext(ioDispatcher) {
        path(attachment).toUri().toASCIIString()
    }

    private fun path(attachment: PromptAttachment): Path {
        val relative = Path.of(attachment.managedPath)
        val segments = relative.map { it.toString() }
        require(!relative.isAbsolute && segments.none { it.isEmpty() || it == "." || it == ".." }) {
            "Некорректный путь вложения «${attachment.name}»."
        }
        require(segments.firstOrNull() == "skill-builder") {
            "Некорректный путь вложения «${attachment.name}»."
        }
        val file = attachments.resolve(relative).normalize()
        require(file.startsWith(attachments)) { "Некорректный путь вложения «${attachment.name}»." }
        require(Files.isRegularFile(file)) { "Вложение «${attachment.name}» недоступно." }
        return file
    }
}
