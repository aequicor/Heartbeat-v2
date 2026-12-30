package io.github.aequicor.heartbeat.features.skillbuilder.data.view

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import io.github.aequicor.heartbeat.features.skillbuilder.data.workspace.GitWorktrees
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.SnapshotExclusions
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.READ
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** Local backing store for a disposable CfAPI namespace. No callback writes to the source. */
internal class CloudFilesProvider(
    private val api: CloudFilesApi,
    private val source: Path,
    private val root: Path,
    // Paths the project excludes from its snapshot are not part of the trial and are never published:
    // state a tool stored for another folder must not reach the trial.
    excluded: Set<String> = setOf(),
    private val log: (String) -> Unit = { System.err.println("heartbeat.skill: $it") },
) {

    internal fun interface Request : Callback {

        fun invoke(info: Pointer, parameters: Pointer)
    }

    private class Child(val path: Path, val name: String, val attrs: BasicFileAttributes)

    private class TransferResult(val processed: Int, val cancelled: Boolean)

    private val index = CloudFilesIndex(root)
    private val exclusions = SnapshotExclusions(excluded)
    // Root-relative and slash-separated, as the project declares its exclusions.
    private val skip: (Path, String, Boolean) -> Boolean = { relative, name, directory ->
        exclusions.excludes(relative.resolve(name).joinToString("/") { it.toString() }, directory)
    }
    // The handle remembers the listing snapshot: the path and the size the platform knows.
    private val identities = ConcurrentHashMap<Long, Child>()
    private val sequence = AtomicLong()
    private val failure = AtomicReference<Throwable?>()
    private val git = Path.of(".git")
    private val sourceGit = source.resolve(git)
    private var localGit = false

    // Some runtimes resolve .git before issuing any Git command. Keep that directory local,
    // and publish just its immediate children so objects and refs are still fetched on demand.
    fun prepareGit(linked: Boolean = false) {
        if (linked) {
            GitWorktrees.privateGit(source, root)
            localGit = true
            return
        }
        if (Files.notExists(sourceGit, NOFOLLOW_LINKS)) return
        check(Files.isDirectory(sourceGit, NOFOLLOW_LINKS) && sourceGit.toRealPath() == sourceGit)
        Files.createDirectory(root.resolve(git))
        localGit = true
    }

    fun publishGit() {
        if (localGit && Files.isDirectory(sourceGit, NOFOLLOW_LINKS)) populate(null, sourceGit, git)
    }

    // Writes by the provider process can bypass FETCH_PLACEHOLDERS. Publish just the ancestors
    // of the settings first, so a local directory cannot hide its original siblings. The root is
    // always published: a file created beside the settings must be reported to capture.
    fun prepareSettings(paths: Set<String>) {
        val settings = paths.mapTo(mutableSetOf()) { Path.of(it) }
        val folders = mutableSetOf(Path.of(""))
        for (path in settings) {
            for (depth in 1 until path.nameCount) folders.add(path.subpath(0, depth))
        }
        for (relative in folders) {
            val folder = source.resolve(relative)
            if (index.isPopulated(relative) || Files.notExists(folder, NOFOLLOW_LINKS)) continue
            check(folder.toRealPath() == folder)
            populate(null, folder, relative, settings)
        }
    }

    // Store strong references for the full registration lifetime. The native table contains only pointers.
    private val data = Request { info, params -> respond(info, params, TransferData) }
    private val listing = Request { info, params -> respond(info, params, TransferPlaceholders) }

    @Suppress("TooGenericExceptionCaught") // Nothing may unwind through the native rename callback.
    private val rename = Request { info, _ ->
        try {
            val path = Path.of(info.getPointer(32).getWideString(0) + info.getPointer(104).getWideString(0))
            if (path != root && path.startsWith(root)) index.renamed(root.relativize(path))
        } catch (error: Throwable) {
            failure.compareAndSet(null, error)
        }
    }

    val table = Memory(64).apply {
        clear()
        setInt(0, 0) // FETCH_DATA
        setPointer(8, CallbackReference.getFunctionPointer(data))
        setInt(16, 3) // FETCH_PLACEHOLDERS
        setPointer(24, CallbackReference.getFunctionPointer(listing))
        setInt(32, 12) // NOTIFY_RENAME_COMPLETION
        setPointer(40, CallbackReference.getFunctionPointer(rename))
        setInt(48, -1) // CF_CALLBACK_REGISTRATION_END
    }

    fun changes(
        includeDirectory: (Path) -> Boolean = { true },
        list: (Path) -> Map<String, Int> = { CloudFilesIndex.entries(api, root, it) },
    ): Set<Path> {
        val error = failure.get()
        if (error != null) throw IllegalStateException("Ошибка временной папки CfAPI.", error)
        return index.changes(includeDirectory, list)
    }

    // CF_CALLBACK_INFO -> CF_OPERATION_INFO, 64-bit cfapi.h. Never trust a client-supplied path
    // to select backing data. Only identifiers issued by this view can be resolved.
    @Suppress("TooGenericExceptionCaught") // Report every callback failure to CldApi before returning.
    private fun respond(info: Pointer, params: Pointer, operation: Int) {
        // Allocated before the transfer so even a failing callback can still reply the platform.
        val request = Memory(48).apply {
            clear()
            setInt(0, 48)
            setInt(4, operation)
            setLong(8, info.getLong(8)) // ConnectionKey
            setLong(16, info.getLong(112)) // TransferKey
            if (info.getInt(0) >= 152) setLong(40, info.getLong(144)) // RequestKey
        }
        val offset = if (operation == TransferData) params.getLong(16) else 0L
        val length = if (operation == TransferData) params.getLong(24) else 0L
        try {
            val syncRoot = info.getLong(72) == info.getLong(48)
            val child = if (syncRoot) null else {
                check(info.getInt(96) == 8)
                // An unknown identifier means the callback table is wrong: fail capture.
                checkNotNull(identities[info.getPointer(88).getLong(0)])
            }
            val folder = if (child == null) source else source.resolve(child.path)
            if (operation == TransferData) {
                if (child == null) {
                    declineTransfer(api, log, request, offset, length, "запрос данных к корню синхронизации")
                } else {
                    try {
                        // A per-file read failure (the source changed size, was locked or
                        // removed) declines this file's range; the view stays usable so the
                        // change report - which never reads file contents - still completes.
                        read(request, child, folder, offset, length)
                    } catch (error: IOException) {
                        declineTransfer(
                            api, log, request, offset, length,
                            "передача «${child.path}» не удалась: ${error.message}",
                        )
                    } catch (error: IllegalStateException) {
                        declineTransfer(
                            api, log, request, offset, length,
                            "передача «${child.path}» не удалась: ${error.message}",
                        )
                    }
                }
            } else {
                // Structural failures of a listing poison the view: the change report cannot
                // be trusted without them.
                check(folder.toRealPath().startsWith(source))
                populate(request, folder, child?.path ?: Path.of(""))
            }
        } catch (error: Throwable) {
            // Do not unwind an exception through a Windows worker thread.
            failure.compareAndSet(null, error)
            declineTransfer(api, log, request, offset, length, "сбой колбэка: $error")
        }
    }

    private fun child(path: Path, relative: Path, settings: Set<Path>): Child? {
        val reserved = settings.isNotEmpty() && source.relativize(path) in settings
        if (localGit && path == sourceGit || reserved) return null
        val attrs = Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        val supported = !attrs.isSymbolicLink && !attrs.isOther && (attrs.isDirectory || attrs.isRegularFile)
        val name = path.fileName.toString()
        return if (supported && !skip(relative, name, attrs.isDirectory)) {
            Child(relative.resolve(name), name, attrs)
        } else null
    }

    internal fun populate(request: Pointer?, folder: Path, relative: Path, settings: Set<Path> = setOf()) {
        if (request != null && index.isPopulated(relative)) {
            transfer(request, null, 0, 0, true)
            return
        }
        check(Files.isDirectory(folder, NOFOLLOW_LINKS))
        // Filter before counting batches or assigning identities. An unpublished link must never
        // enter the index, otherwise its absence in the virtual folder looks like a deletion.
        val files = Files.newDirectoryStream(folder).use { children ->
            children.mapNotNull { path -> child(path, relative, settings) }
        }
        val names = linkedSetOf<String>()
        if (folder == source && localGit) names.add(git.toString())
        // A single enumeration can contain thousands of children. Release native storage per batch.
        var start = 0
        do {
            val end = minOf(files.size, start + BatchSize)
            val batch = files.subList(start, end)
            val final = end == files.size
            val bytes = batch.sumOf { EntrySize + 8 + (it.name.length + 1L) * 2 }
            Memory(maxOf(1L, bytes)).use { entries ->
                entries.clear()
                var next = batch.size * (EntrySize + 8)
                batch.forEachIndexed { i, child ->
                    val name = child.name
                    val handle = sequence.incrementAndGet()
                    identities[handle] = Child(relative.resolve(name), name, child.attrs)
                    val id = entries.share(batch.size * EntrySize + i * 8L)
                    id.setLong(0, handle)
                    val utf16 = (name + '\u0000').toByteArray(Charsets.UTF_16LE)
                    entries.write(next, utf16, 0, utf16.size)
                    Placeholder.write(entries.share(i * EntrySize), child.attrs, entries.share(next), id)
                    next += utf16.size
                }
                val result = if (request == null) {
                    create(relative, entries, batch.size)
                    TransferResult(batch.size, cancelled = false)
                } else {
                    transfer(request, entries, batch.size, files.size, final)
                }
                val published = batch.subList(0, result.processed)
                val collision = checkResults(entries, published, relative, allowExisting = request != null)
                published.mapTo(names) { it.name }
                if (result.cancelled) {
                    index.partiallyPopulated(relative, names)
                    return
                }
                // Windows only disables further enumeration after a wholly successful final batch.
                if (request != null && final && collision) transfer(request, null, 0, files.size, true)
            }
            start = end
        } while (start < files.size)
        index.populated(relative, names)
    }

    private fun checkResults(entries: Pointer, batch: List<Child>, relative: Path, allowExisting: Boolean): Boolean {
        var collision = false
        batch.forEachIndexed { i, child ->
            val result = entries.getInt(i * EntrySize + 72)
            if (allowExisting && result == AlreadyExists) {
                collision = true
            } else if (result < 0) {
                result.checkCloudResult("Создание файла «${relative.resolve(child.name)}»")
            }
        }
        return collision
    }

    private fun create(relative: Path, entries: Pointer, count: Int) {
        if (count == 0) return
        val processed = IntByReference()
        api.CfCreatePlaceholders(WString(root.resolve(relative).toString()), entries, count, 1, processed)
            .checkCloudResult("Подготовка папки «${relative.toString().ifEmpty { "." }}»")
        check(processed.value == count)
    }

    private fun transfer(request: Pointer, entries: Pointer?, count: Int, total: Int, final: Boolean): TransferResult {
        operationParameters().use { response ->
            // Process all siblings even when the trial has already written one of the files.
            response.setInt(Placeholders.Flags, if (final) Placeholders.DisableOnDemand else 0)
            response.setLong(Placeholders.Total, total.toLong())
            if (count != 0) response.setPointer(Placeholders.Entries, entries)
            response.setInt(Placeholders.Count, count)
            val result = api.CfExecute(request, response)
            val processed = response.getInt(Placeholders.Processed)
            if (result == RequestCancelled) {
                check(processed in 0..count)
                return TransferResult(processed, cancelled = true)
            }
            result.checkCloudResult("Получение списка файлов")
            check(processed == count)
            return TransferResult(processed, cancelled = false)
        }
    }

    // Serve only the size the platform knows from the listing. A source file that changed size
    // after the listing fails this one read; the change report does not read file contents.
    private fun read(request: Pointer, child: Child, file: Path, offset: Long, length: Long) {
        val remembered = child.attrs.size()
        if (offset < 0 || length <= 0 || offset >= remembered) {
            declineTransfer(
                api, log, request, offset, length,
                "чтение «${child.path}» вне известного размера $remembered",
            )
            return
        }
        val end = offset + minOf(length, remembered - offset)
        // The served range stays 4KB aligned unless it ends on the placeholder's logical EoF.
        val limit = if (end == remembered) remembered else (end + 4095) and -4096L
        try {
            FileChannel.open(file, READ, NOFOLLOW_LINKS).use { input ->
                Memory(ChunkSize).use { memory ->
                    hydrate(api, log, request, input, memory, child.path, offset, limit, end)
                }
            }
        } catch (error: IOException) {
            // The source changed size, was locked or removed: per-file, the view stays usable.
            declineTransfer(api, log, request, offset, length, "передача «${child.path}» не удалась: ${error.message}")
        }
    }

    // Offsets for the x64 CF_OPERATION_PARAMETERS.TransferPlaceholders union member.
    private object Placeholders {
        const val Flags = 8L
        const val Total = 16L
        const val Entries = 24L
        const val Count = 32L
        const val Processed = 36L
        const val DisableOnDemand = 2
    }

    // x64 CF_PLACEHOLDER_CREATE_INFO, including the embedded CF_FS_METADATA.
    private object Placeholder {
        const val Created = 8L
        const val Accessed = 16L
        const val Written = 24L
        const val Changed = 32L
        const val Attributes = 40L
        const val Size = 48L
        const val Identity = 56L
        const val IdentityLength = 64L
        const val Flags = 68L
        const val MarkInSync = 2
        private const val FileAttributeDirectory = 0x10
        private const val FileAttributeNormal = 0x80

        /** CF_PLACEHOLDER_CREATE_INFO, with CF_FS_METADATA embedded at byte 8. */
        fun write(entry: Pointer, attrs: BasicFileAttributes, name: Pointer, id: Pointer) {
            entry.setPointer(0, name)
            entry.setLong(Created, ticks(attrs.creationTime().toMillis()))
            entry.setLong(Accessed, ticks(attrs.lastAccessTime().toMillis()))
            val modified = ticks(attrs.lastModifiedTime().toMillis())
            entry.setLong(Written, modified)
            entry.setLong(Changed, modified)
            entry.setInt(Attributes, if (attrs.isDirectory) FileAttributeDirectory else FileAttributeNormal)
            entry.setLong(Size, if (attrs.isDirectory) 0 else attrs.size())
            entry.setPointer(Identity, id)
            entry.setInt(IdentityLength, Long.SIZE_BYTES)
            entry.setInt(Flags, MarkInSync)
        }
    }

    private companion object {
        const val TransferData = 0
        const val TransferPlaceholders = 4
        const val AlreadyExists = 0x800700B7.toInt() // HRESULT_FROM_WIN32(ERROR_ALREADY_EXISTS)
        const val EntrySize = 88L
        const val BatchSize = 256
    }
}

// The client stopped waiting for this callback. Do not fail the sync root or reply a second time.
private const val RequestCancelled = 0x8007018E.toInt() // HRESULT_FROM_WIN32(ERROR_CLOUD_FILE_REQUEST_CANCELED)
private const val CloudFileUnsuccessful = -1073688814 // STATUS_CLOUD_FILE_UNSUCCESSFUL
private const val ChunkSize = 1024L * 1024L

private const val ParameterSize = 40
private const val TransferStatus = 12L
private const val TransferBuffer = 16L
private const val TransferOffset = 24L
private const val TransferLength = 32L
private const val WindowsEpochOffsetMillis = 11_644_473_600_000L
private const val TicksPerMillisecond = 10_000L

private fun operationParameters() = Memory(ParameterSize.toLong()).apply {
    clear()
    setInt(0, ParameterSize)
}

private fun ticks(millis: Long): Long = (millis + WindowsEpochOffsetMillis) * TicksPerMillisecond

/** Serves the [from, to) range from [input] in aligned chunks, declining failures per file. */
@Suppress("NestedBlockDepth")
private fun hydrate(
    api: CloudFilesApi,
    log: (String) -> Unit,
    request: Pointer,
    input: FileChannel,
    memory: Memory,
    path: Path,
    from: Long,
    limit: Long,
    end: Long,
) {
    var at = from and -4096L
    while (at < limit) {
        val count = minOf(ChunkSize, limit - at)
        memory.clear()
        val buffer = memory.getByteBuffer(0, count)
        input.position(at)
        var filled = 0
        while (buffer.hasRemaining()) {
            val chunk = input.read(buffer)
            if (chunk < 0) break
            filled += chunk
        }
        if (filled <= 0) {
            declineTransfer(api, log, request, at, end - at, "источник «$path» недоступен")
            return
        }
        operationParameters().use { response ->
            response.setPointer(TransferBuffer, memory)
            response.setLong(TransferOffset, at)
            response.setLong(TransferLength, filled.toLong())
            val result = api.CfExecute(request, response)
            if (result == RequestCancelled) return
            if (filled.toLong() == count) result.checkCloudResult("Чтение файла")
        }
        at += filled
    }
}

/** Reply an unsuccessful range so the reader of one file fails without poisoning the view. */
private fun declineTransfer(
    api: CloudFilesApi,
    log: (String) -> Unit,
    request: Pointer,
    offset: Long,
    length: Long,
    reason: String,
) {
    operationParameters().use { response ->
        response.setInt(TransferStatus, CloudFileUnsuccessful)
        response.setLong(TransferOffset, offset)
        response.setLong(TransferLength, length)
        runCatching { api.CfExecute(request, response) }
    }
    log("CfAPI · передача отклонена: $reason (смещение $offset, длина $length)")
}
