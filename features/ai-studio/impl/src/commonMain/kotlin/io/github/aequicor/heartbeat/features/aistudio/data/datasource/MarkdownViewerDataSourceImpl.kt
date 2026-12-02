package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.features.aistudio.api.StudioLocalProjectCatalog
import io.github.aequicor.heartbeat.features.aistudio.data.dao.MarkdownViewerDao
import io.github.aequicor.heartbeat.features.aistudio.data.workspace.attachmentFileSystem
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatAttachmentDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatHistoryDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.MarkdownViewerDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.DiagramSourceSaveException
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.MarkdownViewerException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentCopyTarget
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatImage
import io.github.aequicor.heartbeat.features.aistudio.domain.model.DiagramSourceRevision
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectId
import io.github.aequicor.heartbeat.features.aistudio.domain.model.isMarkdownAttachment
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.encoding.Base64
import kotlin.uuid.Uuid

@Inject
internal class MarkdownViewerDataSourceImpl(
    private val dao: MarkdownViewerDao,
    private val history: ChatHistoryDataSource,
    private val attachments: ChatAttachmentDataSource,
    private val projects: StudioLocalProjectCatalog,
    dataDirectory: String,
    @Named("io") private val ioDispatcher: CoroutineDispatcher,
    @Named("markdown-viewer-writes") private val writes: Mutex,
) : MarkdownViewerDataSource {

    private val files = attachmentFileSystem()
    private val managed = ManagedAttachmentFiles(dataDirectory.toPath() / "attachments", files)

    @Throwable(MarkdownViewerException::class, CancellationException::class)
    override suspend fun resolveLinkedFile(
        sessionId: String,
        parentId: String,
        parent: AttachmentLocation?,
        target: String,
    ): ChatAttachment? = withContext(ioDispatcher) {
        try {
            val relative = target.removePrefix("./").decodePath()
            val explicitId = relative.takeIf { it.startsWith("file:", ignoreCase = true) }
                ?.substringAfter(':')?.takeIf(AttachmentId::matches)
            if (explicitId == null && !relative.isLocalRelativeLink()) return@withContext null

            val members = dao.sessionFiles(sessionId)
            val parentRecord = members.firstOrNull { it.id == parentId }?.toDomain()
            val root = projectRoot(sessionId)
            val parentPath = workingParent(root, parentRecord?.source?.location ?: parent)
            if (parentRecord == null && parentPath == null) return@withContext null

            val candidates = members.mapNotNull { record ->
                if (record.id == parentId) return@mapNotNull null
                val file = record.toDomain()
                val matches = if (explicitId != null) record.id == explicitId || file.id == explicitId
                else '/' !in relative && file.name == relative
                record.id.takeIf { matches }?.let { it to file }
            }.distinctBy { (_, file) -> file.id }
            if (candidates.isNotEmpty()) {
                val (snapshot, file) = candidates.singleOrNull() ?: return@withContext null
                if (!file.supportsPreview()) return@withContext null
                return@withContext history.file(snapshot).takeIf { it.image != null || !it.base64Encoded }
                    ?.copy(storageId = snapshot)
            }
            if (explicitId != null || root == null || parentPath == null) return@withContext null
            val location = checkedWorkingPath(root, checkNotNull(parentPath.parent) / relative) ?: return@withContext null
            if (location == parentPath || !linkedKind(location.name, null)) return@withContext null
            readWorkingFile(location)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    @Throwable(MarkdownViewerException::class, CancellationException::class)
    override suspend fun saveOriginal(
        sessionId: String,
        parentId: String,
        source: AttachmentLocation?,
        expected: String,
        text: String,
    ) = operation {
        val caller = currentCoroutineContext()
        writes.withLock {
            withContext(ioDispatcher) {
                val path = writablePath(sessionId, parentId, source)
                try {
                    files.openReadWrite(path, mustExist = true).close()
                } catch (failure: IOException) {
                    throw MarkdownViewerException.Unavailable(failure)
                }
                caller.ensureActive()
                // The existing platform compare-and-replace retains metadata on local source files.
                try {
                    attachments.replaceDiagramSource(
                        AttachmentLocation.Original(path.toString()), DiagramSourceRevision(expected), DiagramSourceRevision(text),
                    )
                } catch (failure: DiagramSourceSaveException) {
                    when (failure) {
                        is DiagramSourceSaveException.Conflict -> throw MarkdownViewerException.Conflict()
                        is DiagramSourceSaveException.WriteFailed -> throw MarkdownViewerException.WriteFailed(failure)
                        is DiagramSourceSaveException.Unavailable -> {
                            if (source !is AttachmentLocation.ManagedCopy) throw MarkdownViewerException.Unavailable(failure)
                            replaceManagedSource(path, expected, text)
                        }
                    }
                }
            }
        }
    }

    @Throwable(MarkdownViewerException::class, CancellationException::class)
    override suspend fun saveCopy(
        sessionId: String,
        parentId: String,
        operationId: String,
        name: String,
        text: String,
    ): ChatAttachment = operation {
        val caller = currentCoroutineContext()
        val id = Uuid.parse(operationId).toString()
        val scopeId = Uuid.parse(sessionId).toString()
        writes.withLock {
            withContext(ioDispatcher) {
                dao.copy(sessionId, id)?.let { return@withContext history.file(it.id).copy(storageId = it.id) }
                if (dao.sessionFiles(sessionId).none { it.id == parentId } && dao.projectId(sessionId) == null) {
                    throw MarkdownViewerException.Unavailable()
                }
                val target = AttachmentCopyTarget(ProjectId.Ungrouped.value.toString(), scopeId, isDraft = false, generatedImage = false)
                val staged = managed.store(target, name, MarkdownMime, originalUri = null) { Buffer().writeUtf8(text) }
                val location = staged.location as AttachmentLocation.ManagedCopy
                var registered = false
                try {
                    caller.ensureActive()
                    withContext(NonCancellable) {
                        registered = dao.registerCopy(sessionId, staged.copy(id = id))
                        if (!registered) throw MarkdownViewerException.CopyNameTaken()
                    }
                } finally {
                    if (!registered) runCatching { managed.discard(location) }
                }
                ChatAttachment(id, name, "Markdown", text, null, id, staged.sizeBytes, mimeType = MarkdownMime,
                    source = staged.copy(id = id))
            }
        }
    }

    @Throwable(MarkdownViewerException::class, CancellationException::class)
    private suspend fun replaceManagedSource(path: Path, expected: String, text: String) {
        val temporary = checkNotNull(path.parent) / ".heartbeat-markdown-${Uuid.random()}.tmp"
        try {
            files.write(temporary, mustCreate = true) { writeUtf8(text) }
            val base = expected.encodeToByteArray()
            if (!files.read(path) { readAttachmentBytes(base.size) }.contentEquals(base)) {
                throw MarkdownViewerException.Conflict()
            }
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) { files.atomicMove(temporary, path) }
        } finally {
            runCatching { files.delete(temporary) }
        }
    }

    private suspend fun writablePath(sessionId: String, id: String, offered: AttachmentLocation?): Path {
        val source = offered ?: throw MarkdownViewerException.Unavailable()
        val record = dao.sessionFiles(sessionId).firstOrNull { it.id == id }
        val stored = record?.toDomain()?.source?.location
        if (record != null && stored != source) throw MarkdownViewerException.Unavailable()
        val resolved = try {
            when (source) {
                is AttachmentLocation.ManagedCopy -> source.takeIf { stored != null }?.let(managed::path)
                is AttachmentLocation.Original -> if (stored != null) {
                    val path = source.reference.localAbsolutePath()
                    path?.let(files::canonicalize)?.takeIf { files.metadata(it).isRegularFile }
                } else workingParent(projectRoot(sessionId), source)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw MarkdownViewerException.Unavailable(failure)
        }
        return resolved ?: throw MarkdownViewerException.Unavailable()
    }

    private suspend fun projectRoot(sessionId: String): Path? {
        val directory = dao.projectId(sessionId)?.let { projects.directoryFor(it).getOrNull() } ?: return null
        return canonicalPath(directory.toPath())
    }

    private fun canonicalPath(path: Path): Path? = try {
        files.canonicalize(path)
    } catch (_: IOException) {
        null
    }

    private fun workingParent(root: Path?, location: AttachmentLocation?): Path? {
        val original = location?.originalUri?.localAbsolutePath()
        if (root == null || original == null) return null
        val checked = checkedWorkingPath(root, original) ?: return null
        return try {
            files.source(checked).close()
            checked
        } catch (_: IOException) {
            null
        }
    }

    private fun checkedWorkingPath(root: Path, target: Path): Path? {
        val canonical = canonicalPath(target) ?: return null
        return canonical.takeIf {
            it.root == root.root && it.segments.size > root.segments.size &&
                it.segments.take(root.segments.size) == root.segments && files.metadata(it).isRegularFile
        }
    }

    private fun readWorkingFile(path: Path): ChatAttachment? {
        val suffix = path.name.substringAfterLast('.').lowercase()
        val format = ChatImage.entries.firstOrNull { it.extension == suffix || it == ChatImage.Jpeg && suffix == "jpeg" }
        val limit = if (format != null) ChatImage.MaxBytes else TextLimit
        val bytes = files.read(path) { readAttachmentBytes(limit) }
        if (bytes.size > limit) return null
        val text = if (format == null) bytes.decodeToString(throwOnInvalidSequence = true) else null
        if (text?.contains('\u0000') == true || (format != null && ChatImage.identify(bytes) != format)) return null
        val id = "working-file:$path"
        val markdown = isMarkdownAttachment(path.name)
        val mime = format?.mimeType ?: if (markdown) MarkdownMime else "text/plain"
        return ChatAttachment(
            id, path.name, if (markdown) "Markdown" else path.name.substringAfterLast('.').uppercase(),
            text ?: Base64.encode(bytes), null, null, bytes.size.toLong(),
            image = format?.let { ChatAttachment.Image(it.mimeType, null) },
            mimeType = mime, base64Encoded = format != null,
            source = AttachmentFile(id, path.name, AttachmentLocation.Original(path.toString()), mimeType = mime),
        )
    }

    private suspend inline fun <T> operation(block: () -> T): T = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: MarkdownViewerException) {
        throw failure
    } catch (failure: Exception) {
        throw MarkdownViewerException.WriteFailed(failure)
    }
}

private const val MarkdownMime = "text/markdown"
private const val TextLimit = 1_048_576
private val AttachmentId = Regex("[A-Za-z0-9_-]{1,128}")
private val PreviewExtensions = setOf("md", "markdown", "puml", "plantuml", "mmd", "mermaid", "dot", "gv", "d2", "txt", "diff", "patch", "jpeg")

private fun ChatAttachment.supportsPreview(): Boolean = linkedKind(name, mimeType)

private fun linkedKind(name: String, mimeType: String?): Boolean =
    mimeType?.startsWith("text/") == true || ChatImage.forMimeType(mimeType) != null ||
        name.substringAfterLast('.', "").lowercase().let { suffix ->
            suffix in PreviewExtensions || ChatImage.entries.any { it.extension == suffix }
        }

private fun String.isLocalRelativeLink(): Boolean =
    isNotBlank() && !startsWith('/') && none { it.isISOControl() || it in ":\\?#" }

private fun String.localAbsolutePath(): Path? {
    if (!startsWith("file:", ignoreCase = true)) return toPath().takeIf(Path::isAbsolute)
    val uriPath = substringAfter(':')
    if (uriPath.startsWith("//") && !uriPath.startsWith("///")) return null
    val path = uriPath.removePrefix("//").decodePath()
    val local = if (path.getOrNull(2) == ':' && path.startsWith('/')) path.drop(1) else path
    return local.toPath().takeIf(Path::isAbsolute)
}

private fun String.decodePath(): String {
    if ('%' !in this) return this
    val result = Buffer()
    var start = 0
    while (start < length) {
        val percent = indexOf('%', start).takeUnless { it < 0 } ?: length
        result.writeUtf8(this, start, percent)
        if (percent == length) break
        require(percent + 2 < length)
        result.writeByte(substring(percent + 1, percent + 3).toInt(16))
        start = percent + 3
    }
    return result.readByteArray().decodeToString(throwOnInvalidSequence = true)
}
