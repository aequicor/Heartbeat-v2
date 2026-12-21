package io.github.aequicor.heartbeat.features.skillbuilder.data.view

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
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
) {

    internal fun interface Request : Callback {

        fun invoke(info: Pointer, parameters: Pointer)
    }

    private class Child(val name: String, val attrs: BasicFileAttributes)

    private val index = CloudFilesIndex(root)
    private val identities = ConcurrentHashMap<Long, Path>()
    private val sequence = AtomicLong()
    private val failure = AtomicReference<Throwable?>()
    private val git = Path.of(".git")
    private val sourceGit = source.resolve(git)
    private var localGit = false

    // Some runtimes resolve .git before issuing any Git command. Keep that directory local,
    // and publish just its immediate children so objects and refs are still fetched on demand.
    fun prepareGit() {
        if (Files.notExists(sourceGit, NOFOLLOW_LINKS)) return
        check(Files.isDirectory(sourceGit, NOFOLLOW_LINKS) && sourceGit.toRealPath() == sourceGit)
        Files.createDirectory(root.resolve(git))
        localGit = true
    }

    fun publishGit() {
        if (localGit) populate(null, sourceGit, git)
    }

    // Store strong references for the full registration lifetime. The native table contains only pointers.
    private val data = Request { info, params -> respond(info, params, TransferData) }
    private val listing = Request { info, params -> respond(info, params, TransferPlaceholders) }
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
        failure.get()?.let { throw IllegalStateException("Ошибка временной папки CfAPI.", it) }
        return index.changes(includeDirectory, list)
    }

    // CF_CALLBACK_INFO -> CF_OPERATION_INFO, 64-bit cfapi.h. Never trust a client-supplied path
    // to select backing data. Only identifiers issued by this view can be resolved.
    private fun respond(info: Pointer, params: Pointer, operation: Int) {
        try {
            Memory(48).use { request ->
                request.clear()
                request.setInt(0, 48)
                request.setInt(4, operation)
                request.setLong(8, info.getLong(8)) // ConnectionKey
                request.setLong(16, info.getLong(112)) // TransferKey
                if (info.getInt(0) >= 152) request.setLong(40, info.getLong(144)) // RequestKey
                val offset = if (operation == TransferData) params.getLong(16) else 0L
                val length = if (operation == TransferData) params.getLong(24) else 0L
                try {
                    val relative = if (info.getLong(72) == info.getLong(48)) {
                        Path.of("") // SyncRootFileId
                    } else {
                        check(info.getInt(96) == 8)
                        checkNotNull(identities[info.getPointer(88).getLong(0)])
                    }
                    val file = source.resolve(relative)
                    check(file.toRealPath().startsWith(source))
                    if (operation == TransferData) read(request, file, offset, length)
                    else populate(request, file, relative)
                } catch (error: Throwable) {
                    failure.compareAndSet(null, error)
                    operationParameters().use { response ->
                        response.setInt(12, CloudFileUnsuccessful)
                        if (operation == TransferData) {
                            response.setLong(24, offset)
                            response.setLong(32, length)
                        }
                        api.CfExecute(request, response)
                    }
                }
            }
        } catch (error: Throwable) {
            // Do not unwind an exception through a Windows worker thread.
            failure.compareAndSet(null, error)
        }
    }

    private fun populate(request: Pointer?, folder: Path, relative: Path) {
        check(Files.isDirectory(folder, NOFOLLOW_LINKS))
        // Filter before counting batches or assigning identities. An unpublished link must never
        // enter the index, otherwise its absence in the virtual folder looks like a deletion.
        val files = Files.newDirectoryStream(folder).use { children ->
            children.mapNotNull { path ->
                if (localGit && path == sourceGit) return@mapNotNull null
                val attrs = Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                if (attrs.isSymbolicLink || attrs.isOther || !(attrs.isDirectory || attrs.isRegularFile)) {
                    null
                } else {
                    Child(path.fileName.toString(), attrs)
                }
            }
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
                    names.add(name)
                    val handle = sequence.incrementAndGet()
                    identities[handle] = relative.resolve(name)
                    val id = entries.share(batch.size * EntrySize + i * 8L)
                    id.setLong(0, handle)
                    val utf16 = (name + '\u0000').toByteArray(Charsets.UTF_16LE)
                    entries.write(next, utf16, 0, utf16.size)
                    placeholder(entries.share(i * EntrySize), child.attrs, entries.share(next), id)
                    next += utf16.size
                }
                sendBatch(request, entries, batch.size, files.size, final)
                batch.indices.forEach { entries.getInt(it * EntrySize + 72).checkCloudResult("Создание файла") }
            }
            start = end
        } while (start < files.size)
        index.populated(relative, names)
    }

    private fun sendBatch(request: Pointer?, entries: Pointer, count: Int, total: Int, final: Boolean) {
        if (request == null) {
            if (count == 0) return
            val processed = IntByReference()
            api.CfCreatePlaceholders(WString(root.resolve(git).toString()), entries, count, 1, processed)
                .checkCloudResult("Подготовка .git")
            check(processed.value == count)
            return
        }
        operationParameters().use { response ->
            // Stop on error. Only the final batch marks the folder fully enumerated.
            response.setInt(8, if (final) 3 else 1)
            response.setLong(16, total.toLong())
            if (count != 0) response.setPointer(24, entries)
            response.setInt(32, count)
            api.CfExecute(request, response).checkCloudResult("Получение списка файлов")
            check(response.getInt(36) == count)
        }
    }

    /** CF_PLACEHOLDER_CREATE_INFO, with CF_FS_METADATA embedded at byte 8. */
    private fun placeholder(entry: Pointer, attrs: BasicFileAttributes, name: Pointer, id: Pointer) {
        entry.setPointer(0, name)
        entry.setLong(8, ticks(attrs.creationTime().toMillis()))
        entry.setLong(16, ticks(attrs.lastAccessTime().toMillis()))
        entry.setLong(24, ticks(attrs.lastModifiedTime().toMillis()))
        entry.setLong(32, entry.getLong(24))
        entry.setInt(40, if (attrs.isDirectory) 0x10 else 0x80)
        entry.setLong(48, if (attrs.isDirectory) 0 else attrs.size())
        entry.setPointer(56, id)
        entry.setInt(64, 8)
        entry.setInt(68, 2) // CF_PLACEHOLDER_CREATE_FLAG_MARK_IN_SYNC
    }

    private fun read(request: Pointer, path: Path, offset: Long, length: Long) {
        FileChannel.open(path, READ, NOFOLLOW_LINKS).use { input ->
            val fileSize = input.size()
            require(offset in 0..fileSize && length > 0)
            val end = offset + minOf(length, fileSize - offset)
            val limit = minOf(fileSize, (end + 4095) and -4096L)
            input.position(offset and -4096L)
            Memory(ChunkSize).use { memory ->
                while (input.position() < limit) {
                    val at = input.position()
                    val count = minOf(ChunkSize, limit - at)
                    val buffer = memory.getByteBuffer(0, count)
                    while (buffer.hasRemaining()) check(input.read(buffer) > 0)
                    operationParameters().use { response ->
                        response.setPointer(16, memory)
                        response.setLong(24, at)
                        response.setLong(32, count)
                        api.CfExecute(request, response).checkCloudResult("Чтение файла")
                    }
                }
            }
        }
    }

    private companion object {

        const val TransferData = 0
        const val TransferPlaceholders = 4
        const val CloudFileUnsuccessful = -1073688814 // STATUS_CLOUD_FILE_UNSUCCESSFUL
        const val EntrySize = 88L
        const val BatchSize = 256
        const val ChunkSize = 1024L * 1024L

        fun operationParameters() = Memory(40).apply {
            clear()
            setInt(0, 40)
        }

        fun ticks(millis: Long): Long = (millis + 11644473600000L) * 10000L
    }
}
