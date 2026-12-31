package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.RecoveryFileCopy
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.WindowsDirectoryKey
import io.github.aequicor.heartbeat.features.skillbuilder.data.entity.WorkspaceJournalEntity
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.draft.DeferredDirectoryRemoval
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.draft.DraftEngineLease
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.draft.afterCleanup
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.toOriginalFiles
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.toReplayFiles
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.toCompactPatch
import io.github.aequicor.heartbeat.features.skillbuilder.data.workspace.ExecutionFingerprint
import io.github.aequicor.heartbeat.features.skillbuilder.data.workspace.GitWorktrees
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot.Worktree
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectSettingsDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.matchesReplay
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.SnapshotExclusions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.sensitiveName
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import io.github.aequicor.heartbeat.features.skillbuilder.data.view.ExecutionView
import io.github.aequicor.heartbeat.features.skillbuilder.data.view.CloudFilesView
import io.github.aequicor.heartbeat.features.skillbuilder.data.view.UnionView
import io.github.aequicor.heartbeat.features.skillbuilder.data.view.ViewCleanup
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.charset.CodingErrorAction
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.Base64
import java.util.HexFormat
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** The working tree is never switched. The private journal holds preimages and confirmed edit receipts. */
@Suppress("TooManyFunctions") // One owner controls trial, journal and restore under the same lease.
internal class WorkspaceDataSourceImpl(
    private val ioDispatcher: CoroutineDispatcher,
    private val settingsSource: ProjectSettingsDataSource,
    private val temporaryRoot: Path = Path.of(System.getProperty("java.io.tmpdir")),
    private val cleanupExecutor: Executor = ioDispatcher.limitedParallelism(1).asExecutor(),
    private val openView: (Path, Path, Set<String>) -> ExecutionView? = { source, owner, excluded ->
        ExecutionView.open(source, owner, excluded)
    },
) : WorkspaceDataSource {

    private companion object {
        const val UnconfirmedFileLimit = 10
        const val RepairSourceLimit = 32
        const val RepairFileLimit = 3
        // Repair writes have a separate budget from the size of files captured for the report.
        const val RepairReplacementBytes = 64 * 1024
    }

    // The transfer judge must never be able to request an arbitrary directory by path.
    private class CopyLease(
        val source: Path,
        val key: Any,
        val omitted: Set<String>,
        val excluded: Set<String>,
        val forDraft: Boolean = false,
    ) {

        val repair = AtomicReference<RepairReceipt?>()
    }

    private data class FileStamp(val size: Long, val modified: FileTime)

    private class RepairReceipt(
        val trial: ProjectTrial,
        val sources: Map<String, String>,
        val journal: WorkspaceJournalEntity,
        val manifest: Map<String, String>,
        val original: ExecutionResult.Artifacts,
    ) {

        val consumed = AtomicBoolean()
    }

    private val activeViews = ConcurrentHashMap<Path, ExecutionView>()
    private val activeTrials = ConcurrentHashMap<Path, ViewTrial>()
    private val copies = ConcurrentHashMap<Path, CopyLease>()
    // Coordinate the copy with installing the first variant and deleting the backup, never with the agent turn.
    private val draftCopyLock = Mutex()
    private val draftBaselines = mutableMapOf<Path, Path>()
    private val io = FileIo()
    private val paths = WorkspacePaths()
    private val snapshots = WorkspaceSnapshots()
    private val artifacts = WorkspaceArtifacts()
    private val recovery = WorkspaceRecovery()
    private val views = WorkspaceViews()
    private val worktrees = GitWorktrees()

    override fun isExecutionView(directory: String): Boolean =
        activeTrials.values.any { it.directory == directory }

    /** A draft session may only write in a disposable project copy leased by this workspace. */
    internal suspend fun isDraftCopy(directory: String): Boolean = withContext(ioDispatcher) {
        val copy = Path.of(directory)
        val lease = copies[copy]?.takeIf { it.forDraft } ?: return@withContext false
        copy.directoryKey() == lease.key
    }

    private fun Path.directoryKey(): Any? = try {
        val attributes = Files.readAttributes(this, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        if (!attributes.isDirectory || toRealPath() != this) null
        else attributes.fileKey() ?: if (fileSystem.separator == "\\") WindowsDirectoryKey.read(this) else null
    } catch (_: NoSuchFileException) {
        null
    }

    override suspend fun project(
        directory: String,
        index: Boolean,
        reviewed: Set<String>,
    ): WorkspaceDataSource.Project =
        withContext(ioDispatcher) {
            check(directory.isNotBlank()) { "Выберите проект с рабочей папкой" }
            val root = Path.of(directory).toRealPath()
            check(Files.isDirectory(root))
            val excluded = if (index || reviewed.isNotEmpty()) exclusions(root.toString())
            else setOf()
            paths.checkIncluded(reviewed, excluded)
            val files = if (index) snapshots.fileIndex(root, excluded) else listOf()
            WorkspaceDataSource.Project(root.toString(), files, artifacts.settings(root, reviewed))
        }

    private suspend fun exclusions(path: String): Set<String> =
        worktrees[Path.of(path)]?.exclusions ?: settingsSource.exclusions(path)

    override suspend fun openWorktree(project: String, saved: Worktree?, recreate: Boolean): Worktree =
        withContext(ioDispatcher) {
            val excluded = saved?.exclusions ?: settingsSource.settings(project, repairPrivateIgnore = false)
                .exclusions.mapTo(mutableSetOf()) { it.path }
            worktrees.open(Path.of(project), paths.temporaryBase(project), saved, recreate, excluded)
        }

    override suspend fun removeWorktree(tree: Worktree): Boolean = withContext(ioDispatcher) {
        runCatching { worktrees.remove(tree) }.rethrowCancellation().getOrDefault(false)
    }

    override suspend fun fingerprint(path: String): String = withContext(ioDispatcher) {
        val root = Path.of(path)
        snapshots.digest(root, excluded = exclusions(root.toString()))
    }

    override suspend fun executionFingerprint(path: String, previous: String?): String = withContext(ioDispatcher) {
        if (previous != null && !previous.startsWith("view:")) return@withContext fingerprint(path)
        val root = Path.of(path)
        worktrees[root]?.let { tree ->
            worktrees.verify(tree)
            val head = GitWorktrees.git(root, "rev-parse", "--verify", "HEAD")
            val stamp = ExecutionFingerprint(root, head) { io.readBytes(it, ConfigurationContentLimit) }
            return@withContext WorktreePrefix + stamp.calculate(null)
        }
        val key = checkNotNull(root.directoryKey()) { "Рабочая папка недоступна." }
        ExecutionFingerprint(root, key) { io.readBytes(it, ConfigurationContentLimit) }.calculate(previous)
    }

    override suspend fun temporary(root: String?): String = withContext(ioDispatcher) {
        val folder = Files.createTempDirectory(paths.temporaryBase(root), "heartbeat-skill-")
        io.protect(folder, true)
        paths.writeJournal(folder, WorkspaceJournalEntity(UUID.randomUUID().toString()))
        folder.toString()
    }

    override suspend fun <T> dialog(root: String?, action: suspend (directory: String) -> T): T {
        suspend fun chat(directory: String) =
            DraftEngineLease.use(analysisDirectory = directory, assistant = true) { action(directory) }

        return if (root == null) isolated(null, copyProject = false, action = ::chat)
        else chat(project(root, index = false).path)
    }

    override suspend fun <T> isolated(
        root: String?,
        copyProject: Boolean,
        forDraft: Boolean,
        action: suspend (directory: String) -> T,
    ): T = withContext(ioDispatcher) {
        require(!copyProject || root != null)
        val scratch = Files.createTempDirectory(paths.temporaryBase(root), "heartbeat-check-")
        val key = checkNotNull(scratch.directoryKey()) { "Не удалось подтвердить идентичность проверочной папки." }
        val windows = scratch.fileSystem.separator == "\\"
        val result = runCatching {
            io.protect(scratch, true)
            if (copyProject) {
                val source = Path.of(requireNotNull(root))
                copies[scratch] = if (forDraft) draftCopyLock.withLock { draftCopy(source, scratch, key) } else {
                    val excluded = exclusions(root)
                    CopyLease(source, key, snapshots.backup(source, scratch, excluded), excluded)
                }
            }
            val directory = scratch.toString()
            when {
                forDraft && !copyProject -> DraftEngineLease.use(analysisDirectory = directory) { action(directory) }
                windows && forDraft -> DraftEngineLease.use { action(directory) }
                else -> action(directory)
            }
        }
        val cleanup = runCatching {
            copies.remove(scratch)
            if (windows) {
                val removal = DeferredDirectoryRemoval(scratch, ioDispatcher.asExecutor()) {
                    scratch.directoryKey() == key
                }
                removal.remove { io.removeTree(scratch) }
            } else if (scratch.directoryKey() == key) io.removeTree(scratch)
        }
        result.afterCleanup(cleanup)
    }

    private suspend fun draftCopy(root: Path, scratch: Path, key: Any): CopyLease {
        val owner = draftBaselines[root]
        val baseline = owner?.resolve("baseline") ?: root
        check(Files.isDirectory(baseline, NOFOLLOW_LINKS) && baseline.toRealPath() == baseline)
        val excluded = if (owner == null) {
            worktrees[root]?.exclusions ?: settingsSource.settings(root.toString(), repairPrivateIgnore = false)
                .exclusions.mapTo(mutableSetOf()) { it.path }
        } else {
            val journal = paths.journal(owner)
            check(journal.root == root.toString() && journal.operation in setOf("trial", "run"))
            journal.excluded.toSet()
        }
        val omitted = snapshots.backup(baseline, scratch, excluded)
        return CopyLease(baseline, key, omitted, excluded, forDraft = true)
    }

    override suspend fun exclusive(
        folder: String,
        root: String,
        fingerprint: String,
        operation: String?,
        action: suspend () -> Unit,
    ) = withContext(ioDispatcher) {
        val target = paths.owned(folder)
        // The journal is replaced atomically, so the lock must live on a separate stable inode.
        FileChannel.open(target.resolve(".lease"), WRITE, CREATE, NOFOLLOW_LINKS).use { channel ->
            val lease = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            }
            checkNotNull(lease) { "Мастер уже работает с этой папкой. Дождитесь завершения." }.use {
                if (operation != null) {
                    val journal = paths.journal(target)
                    val excluded = if (operation == "apply") {
                        exclusions(root).toList()
                    } else journal.excluded
                    paths.writeJournal(target, journal.copy(
                        root = root, fingerprint = fingerprint, operation = operation, excluded = excluded,
                    ))
                }
                action()
            }
        }
    }

    override suspend fun prepare(
        folder: String,
        root: String,
        fingerprint: String,
        transactional: Boolean,
        keep: Boolean,
    ): Unit = withContext(ioDispatcher) {
        val target = paths.owned(folder)
        val directory = Path.of(root)
        check(!target.toRealPath().startsWith(directory.toRealPath())) { "Журнал должен быть вне проекта" }
        val configured = exclusions(directory.toString())
        if (fingerprint.startsWith("view:")) {
            check(!keep && executionFingerprint(root, fingerprint) == fingerprint) { "Рабочая папка изменилась." }
            val journal = paths.journal(target)
            paths.writeJournal(target, journal.copy(root = root, fingerprint = fingerprint, operation = "run",
                excluded = configured.toList()))
            return@withContext
        }
        check(snapshots.digest(directory, excluded = configured) == fingerprint) { "Изменения в рабочей папке" }
        val omitted = snapshots.backup(directory, target.resolve("baseline"), configured)
        check(snapshots.digest(directory, excluded = configured) == fingerprint) {
            "Папка изменилась во время сохранения исходного состояния"
        }
        val journal = paths.journal(target)
        paths.writeJournal(target, journal.copy(root = root, fingerprint = fingerprint, operation = "run",
            transactional = transactional, keep = keep, omitted = omitted, excluded = configured.toList()))
        draftCopyLock.withLock { draftBaselines[directory] = target }
    }

    override suspend fun variant(
        folder: String,
        files: Map<String, String?>,
        onPreparing: (String) -> Unit,
    ): WorkspaceDataSource.Trial = withContext(ioDispatcher) {
        val owner = paths.owned(folder)
        val value = paths.journal(owner)
        check(value.operation == "run" && value.edits.isEmpty()) { "Предыдущий повтор ещё не восстановлен." }
        val root = checkNotNull(value.root)
        if (value.isView()) return@withContext views.openTrial(owner, value, files, onPreparing)
        val previous = artifacts.settings(owner.resolve("baseline"), files.keys)
        check(files.keys.none { it in value.omitted }) { "Недоступен исходный файл настроек." }
        installConfiguration(folder, root, checkNotNull(value.fingerprint), files, previous, "trial")
        ProjectTrial(owner, root, files)
    }

    override suspend fun resume(
        folder: String,
        root: String,
        files: Map<String, String?>,
    ): WorkspaceDataSource.Trial = withContext(ioDispatcher) {
        val owner = paths.owned(folder)
        val value = paths.journal(owner)
        check(value.operation == "trial" && value.root == root) {
            "Прерванное исполнение недоступно. Запустите серию заново."
        }
        if (value.isView()) {
            return@withContext checkNotNull(activeTrials[owner]) {
                "Временное окружение закрыто. Повторите исполнение."
            }
        }
        ProjectTrial(owner, root, files)
    }

    override suspend fun validate(files: Map<String, String?>): Unit = withContext(ioDispatcher) {
        check(files.size <= ConfigurationFileLimit) { "В гипотезе больше $ConfigurationFileLimit файлов." }
        paths.checkIncluded(files.keys, setOf())
        for ((name, text) in files) {
            check(text.orEmpty().toByteArray().size <= ConfigurationContentLimit) {
                "Размер файла $name превышает $ConfigurationContentLimit байт."
            }
            check(!containsSecrets(text.orEmpty())) { "Файлы гипотезы не должны содержать секреты." }
        }
    }

    /** Journal every preimage before the first write. A cancelled apply can always be inspected and recovered. */
    override suspend fun apply(
        folder: String,
        root: String,
        fingerprint: String,
        files: Map<String, String?>,
        reviewedBefore: Map<String, String?>,
    ): Unit = installConfiguration(folder, root, fingerprint, files, reviewedBefore, "apply")

    private suspend fun installConfiguration(
        folder: String,
        root: String,
        fingerprint: String,
        files: Map<String, String?>,
        reviewedBefore: Map<String, String?>,
        operation: String,
    ): Unit =
        withContext(ioDispatcher) {
            validate(files)
            val target = paths.owned(folder)
            val journal = paths.journal(target)
            val excluded = journal.excluded.toSet()
            paths.checkIncluded(files.keys, excluded)
            val digest = installationBaseline(root, operation, fingerprint) {
                snapshots.digest(Path.of(root), excluded = excluded)
            }
            val owner = journal.owner
            val changes = files.entries.mapIndexed { index, (name, text) ->
                val path = paths.safeTarget(Path.of(root), name)
                val before = io.read(path)
                val previous = before?.let { io.decode(it).toString(Charsets.UTF_8) }
                check(name in reviewedBefore && reviewedBefore[name] == previous) {
                    "Файл «$name» не совпадает с просмотренной версией."
                }
                check(text != null || before != null) { "Файл для удаления отсутствует" }
                name to WorkspaceJournalEntity.Change(before, text?.let { io.encode(it.toByteArray()) },
                    if (text == null) null else paths.stagingName(name, owner, index))
            }.toMap()
            paths.writeJournal(target, journal.copy(root = root, fingerprint = fingerprint,
                operation = operation, changes = changes, applicationBaseline = digest,
                directories = files.keys.flatMap { name ->
                    generateSequence(Path.of(name).parent) { it.parent }.map(io::portable).toList()
                }.distinct().filter { !Files.exists(Path.of(root).resolve(it), NOFOLLOW_LINKS) }))
            changes.forEach { (name, change) ->
                currentCoroutineContext().ensureActive()
                io.install(Path.of(root), name, change)
            }
            snapshots.checkChanges(Path.of(root), changes, true)
            snapshots.verifyAppliedBaseline(Path.of(root), paths.journal(target))
        }

    /** Keep committed reviewed files; roll back interrupted writes only when no third-party file has changed. */
    override suspend fun recover(
        folder: String,
        root: String,
        fingerprint: String,
        applied: Boolean,
        intermediate: Boolean,
    ): Unit = withContext(ioDispatcher) { recovery.recover(folder, root, fingerprint, applied, intermediate) }

    override suspend fun forceRecover(folder: String, root: String, fingerprint: String): Unit =
        withContext(ioDispatcher) { recovery.forceRecover(folder, root, fingerprint) }

    override suspend fun clean(folder: String): Unit = withContext(ioDispatcher) {
        val owner = paths.owned(folder)
        draftCopyLock.withLock { draftBaselines.values.remove(owner) }
        val key = checkNotNull(owner.directoryKey())
        val token = paths.journal(owner).owner
        if (owner in activeViews.keys) views.discardView(owner)
        val windows = owner.fileSystem.separator == "\\"
        if (windows) views.discardOrphans(owner)
        ViewCleanup.finish(owner) {
            check(owner.directoryKey() == key && paths.journal(owner).owner == token)
            if (windows) {
                check(CloudFilesView.roots(owner).isEmpty()) { "Временная папка CfAPI изменилась перед удалением." }
            } else views.discardOrphans(owner)
            io.removeTree(owner)
        }
    }

    override suspend fun prepareReview(folder: String, path: String): String = withContext(ioDispatcher) {
        val owner = paths.owned(folder)
        val journal = paths.journal(owner)
        check(journal.root == path && journal.operation == "run")
        val root = Path.of(path)
        val excluded = journal.excluded.toSet()
        val digest = snapshots.digest(root, excluded = excluded)
        if (journal.isView()) {
            val copy = owner.resolve("baseline")
            // An earlier point may have been removed while its worker was running.
            if (Files.exists(copy, NOFOLLOW_LINKS)) io.removeTree(copy)
            val omitted = snapshots.backup(root, copy, excluded)
            check(snapshots.digest(root, excluded = excluded) == digest) {
                "Рабочая папка изменилась при подготовке ручной проверки."
            }
            paths.writeJournal(owner, journal.copy(reviewOmitted = omitted))
        }
        digest
    }

    /** Save the exact bytes, including absent and empty files. Report diffs may be compact or truncated. */
    override suspend fun expose(
        folder: String,
        trial: WorkspaceDataSource.Trial,
        result: ExecutionResult,
        files: Set<String>,
        baseline: String?,
        started: Long,
    ): Unit = withContext(ioDispatcher) {
        val owner = paths.owned(folder)
        val journal = paths.journal(owner)
        val root = Path.of(checkNotNull(journal.root))
        val view = Path.of(trial.directory)
        val excluded = journal.excluded.toSet()
        val captured = checkNotNull(result.artifacts)
        val names = files + captured.changedFiles
        paths.checkIncluded(names, excluded)
        check(names.size <= ConfigurationFileLimit && !captured.omittedFiles) {
            "Не все изменения доступны. Перенос остановлен."
        }
        val isolated = journal.isView()
        check(journal.operation == "trial" && journal.reviewId == null) { "Журнал прогона изменился." }
        check(if (isolated) activeTrials[owner] === trial else view == root) { "Окружение прогона закрыто." }
        val original = owner.resolve("baseline")
        val digest = baseline ?: snapshots.digest(root, excluded = excluded)
        val omitted = when {
            !isolated -> journal.omitted
            baseline != null -> journal.reviewOmitted
            else -> {
                if (Files.exists(original, NOFOLLOW_LINKS)) io.removeTree(original)
                snapshots.backup(root, original, excluded)
            }
        }
        check(names.none { it in omitted }) { "Исходный файл недоступен для восстановления." }
        val changes = captureReviewFiles(names, journal, original, view, started.takeIf { baseline == null })
        check(!isolated || trial.capture() == captured) { "Изменения исполнителя не совпали с сохранённым ответом." }
        val directories = names.flatMap { name ->
            generateSequence(Path.of(name).parent) { it.parent }.map(io::portable).toList()
        }.distinct().filter { Files.notExists(original.resolve(it), NOFOLLOW_LINKS) }
        val staged = journal.copy(
            changes = changes, directories = directories, applicationBaseline = digest,
            reviewId = result.id, reviewOmitted = omitted,
        )
        check(Json.encodeToString(staged.copy(reviewReady = true, reviewRestored = true)).toByteArray().size <=
            JournalContentLimit) {
            "Слишком много изменений для безопасного восстановления."
        }
        paths.writeJournal(owner, staged)
        if (isolated) views.discardView(owner)
        installReview(owner, staged, retry = false)
    }

    private fun captureReviewFiles(
        names: Set<String>,
        journal: WorkspaceJournalEntity,
        original: Path,
        view: Path,
        lateStart: Long?,
    ): Map<String, WorkspaceJournalEntity.Change> {
        val root = Path.of(checkNotNull(journal.root))
        return names.mapIndexed { index, name ->
            val source = paths.safeTarget(root, name)
            if (journal.isView() && lateStart != null) {
                // A breakpoint can be armed after the worker has started.
                val existing = generateSequence(source) { it.parent }.first { Files.exists(it, NOFOLLOW_LINKS) }
                check(Files.getLastModifiedTime(existing, NOFOLLOW_LINKS).toMillis() < lateStart) {
                    "Проверьте изменения $name. Перенос остановлен."
                }
            }
            val before = io.read(paths.safeTarget(original, name))
            val target = view.resolve(name)
            val after = if (Files.exists(target, NOFOLLOW_LINKS) && CloudFilesView.isPlaceholderFile(view, target)) {
                io.encode(io.readBytes(target, ArtifactFileLimit))
            } else io.read(paths.safeTarget(view, name))
            name to WorkspaceJournalEntity.Change(before, after, paths.stagingName(name, journal.owner, index))
        }.toMap()
    }

    override suspend fun retryReview(folder: String, execution: String): Unit = withContext(ioDispatcher) {
        val owner = paths.owned(folder)
        val journal = paths.journal(owner)
        check(journal.reviewId == execution) { "Нет сохранённых файлов для переноса." }
        if (!journal.reviewReady) installReview(owner, journal, retry = true)
    }

    private suspend fun installReview(owner: Path, staged: WorkspaceJournalEntity, retry: Boolean) {
        val root = Path.of(checkNotNull(staged.root))
        check(root.toRealPath() == root)
        if (staged.isView()) {
            val excluded = staged.excluded.toSet()
            val changed = snapshots.changedPaths(root, owner.resolve("baseline"), excluded, staged.reviewOmitted)
            val pending = staged.changes.filter { (name, change) ->
                io.read(paths.safeTarget(root, name)) != change.after
            }
            val conflicts = changed.filter { name -> !retry || name !in staged.changes || name in pending }
            check(conflicts.isEmpty()) {
                "Проект изменился. Проверьте файлы и повторите перенос. " + conflicts.joinToString()
            }
            snapshots.checkChanges(root, pending, after = false)
            snapshots.verifyAppliedBaseline(root, staged.copy(changes = staged.changes - pending.keys))
            for ((name, change) in pending) io.install(root, name, change)
        }
        snapshots.checkChanges(root, staged.changes, after = true)
        paths.writeJournal(owner, staged.copy(reviewReady = true))
    }

    private suspend fun reviewFiles(
        owner: Path,
        value: WorkspaceJournalEntity,
    ): Map<String, WorkspaceJournalEntity.Change> {
        val root = Path.of(checkNotNull(value.root))
        check(root.toRealPath() == root)
        val original = owner.resolve("baseline")
        val names = snapshots.changedPaths(root, original, value.excluded.toSet(), value.reviewOmitted)
        val edits = linkedMapOf<String, WorkspaceJournalEntity.Change>()
        for (name in names + value.changes.keys) {
            val after = io.read(paths.safeTarget(root, name))
            val expected = if (name in value.changes) value.changes.getValue(name).after
                else io.read(paths.safeTarget(original, name))
            if (after != expected) edits[name] = WorkspaceJournalEntity.Change(expected, after)
        }
        return edits
    }

    private fun reviewDiff(edits: Map<String, WorkspaceJournalEntity.Change>): Map<String, String> =
        edits.mapValues { (name, change) ->
            fun text(content: String?): String? = content?.let {
                val decoded = io.decode(it).decodeToString(throwOnInvalidSequence = true)
                check(!containsSecrets(decoded) && '\u0000' !in decoded) { "Проверьте файл $name вручную." }
                decoded
            }
            toCompactPatch(name, text(change.before), text(change.after))
        }

    override suspend fun inspect(folder: String, execution: String): Map<String, String> = withContext(ioDispatcher) {
        val owner = paths.owned(folder)
        val value = paths.journal(owner)
        check(value.reviewId == execution && value.reviewReady) {
            "Перенос не завершён. Проверьте файлы перед продолжением."
        }
        if (value.reviewRestored) mapOf() else reviewDiff(reviewFiles(owner, value))
    }

    override suspend fun withdraw(folder: String, execution: String, confirmed: Map<String, String>): Unit =
        withContext(ioDispatcher) {
            val owner = paths.owned(folder)
            val value = paths.journal(owner)
            check(value.reviewId == execution && value.reviewReady)
            if (value.reviewRestored) return@withContext
            val root = Path.of(checkNotNull(value.root))
            val edits = reviewFiles(owner, value)
            check(reviewDiff(edits) == confirmed) { "Файлы изменились. Проверьте правки ещё раз." }
            val names = value.changes.keys + edits.keys
            val restore = names.mapIndexed { index, name ->
                val before = if (name in edits) edits.getValue(name).after else value.changes.getValue(name).after
                val original = if (name in value.changes) value.changes.getValue(name).before
                    else io.read(paths.safeTarget(owner.resolve("baseline"), name))
                name to WorkspaceJournalEntity.Change(before, original, paths.stagingName(name, value.owner, index))
            }.toMap()
            snapshots.checkChanges(root, restore, after = false)
            restore.forEach { (name, change) ->
                if (change.before != change.after) {
                    io.install(root, name, change)
                    if (change.after != null) {
                        val baseline = paths.safeTarget(owner.resolve("baseline"), name)
                        io.copyAttributes(baseline, paths.safeTarget(root, name))
                    }
                }
            }
            value.directories.sortedByDescending { it.length }.forEach { name ->
                val path = root.resolve(name)
                if (Files.isDirectory(path, NOFOLLOW_LINKS) && Files.list(path).use { it.findAny().isEmpty }) {
                    Files.delete(path)
                }
            }
            snapshots.checkChanges(root, restore, after = true)
            paths.writeJournal(owner, value.copy(reviewRestored = true))
        }

    override suspend fun replay(
        folder: String,
        execution: String,
        files: Map<String, String?>,
    ): WorkspaceDataSource.Trial = withContext(ioDispatcher) {
        val owner = paths.owned(folder)
        val value = paths.journal(owner)
        check(value.reviewId == execution && value.reviewRestored)
        val root = Path.of(checkNotNull(value.root))
        snapshots.checkChanges(root, value.changes, after = false)
        // The evaluator always sees a fresh view of the executor's version, even after an app restart.
        val replay = value.copy(
            fingerprint = executionFingerprint(root.toString()), operation = "run",
            changes = mapOf(), directories = listOf(), edits = mapOf(),
        )
        views.discardView(owner)
        val trial = views.openTrial(owner, replay, files, {}, value.changes - files.keys)
        trial.edited(value.changes.keys)
        trial
    }

    override suspend fun <T> withSavedTrial(
        folder: String,
        path: String,
        artifacts: ExecutionResult.Artifacts,
        files: Map<String, String?>,
        assess: suspend (WorkspaceDataSource.Trial) -> T,
    ): T {
        val owner = withContext(ioDispatcher) { paths.owned(folder) }
        val journal = withContext(ioDispatcher) { paths.journal(owner) }
        check(journal.root == path && journal.operation == "run") { "Рабочая область занята." }
        val fingerprint = checkNotNull(journal.fingerprint)
        suspend fun evaluate(source: String): T {
            try {
                val trial = replaySaved(owner, journal, source, artifacts, files)
                return assess(trial)
            } finally {
                withContext(NonCancellable + ioDispatcher) { views.discardView(owner) }
            }
        }
        val hasFiles = artifacts.changedFiles.isNotEmpty() || files.isNotEmpty()
        if (!hasFiles || executionFingerprint(path, fingerprint) == fingerprint) return evaluate(path)
        check(!journal.isView()) { "Проект изменился после исполнения. Проверьте исходную версию." }
        // A legacy in-place run can leave the changed files in the checkout. Rebuild only in a private copy.
        return isolated(path, copyProject = true) { copy ->
            restoreBaseline(Path.of(copy), artifacts, files.keys)
            check(fingerprint(copy) == fingerprint) { "Не удалось подтвердить исходное состояние проекта." }
            evaluate(copy)
        }
    }

    private fun restoreBaseline(root: Path, saved: ExecutionResult.Artifacts, settings: Set<String>) {
        check(saved.configurationBefore.keys == settings)
        val originals = saved.toOriginalFiles()
        paths.checkIncluded(originals.keys, setOf())
        for ((name, text) in originals) {
            val file = paths.safeTarget(root, name)
            if (text == null) Files.deleteIfExists(file) else {
                Files.createDirectories(file.parent)
                io.replace(file, text.toByteArray())
            }
        }
    }

    private suspend fun replaySaved(
        owner: Path,
        journal: WorkspaceJournalEntity,
        path: String,
        artifacts: ExecutionResult.Artifacts,
        files: Map<String, String?>,
    ): WorkspaceDataSource.Trial = withContext(ioDispatcher) {
        val root = Path.of(path)
        check(root.toRealPath() == root)
        val excluded = exclusions(path)
        val names = artifacts.changedFiles.toSet()
        paths.checkIncluded(names, excluded)
        check(names.none { it in files } && names.size <= ConfigurationFileLimit)
        val before = this@WorkspaceDataSourceImpl.artifacts.settings(root, names)
        val changes = artifacts.toReplayFiles(before).mapValues { (_, text) ->
            val bytes = text?.toByteArray()
            check(bytes == null || bytes.size <= ArtifactFileLimit)
            WorkspaceJournalEntity.Change(null, bytes?.let(io::encode))
        }
        val replay = journal.copy(root = path, fingerprint = executionFingerprint(path), excluded = excluded.toList())
        val trial = views.openTrial(owner, replay, files, {}, changes, savedReview = true)
        trial.edited(names)
        val actual = trial.capture()
        // Empty results in early versions lack the newer explanatory message.
        check(artifacts.matchesReplay(actual)) { "Не удалось восстановить сохранённые изменения для оценки." }
        trial
    }

    private inner class FileIo {

        fun install(root: Path, name: String, change: WorkspaceJournalEntity.Change) {
            val path = paths.safeTarget(root, name)
            check(read(path) == change.before) { "Конфликт изменений. Применение остановлено" }
            if (change.after == null) {
                checkNotNull(change.before)
                Files.delete(path)
            } else {
                Files.createDirectories(path.parent)
                replace(path, decode(change.after), root.resolve(requireNotNull(change.staging))) {
                    check(read(path) == change.before) { "Конфликт изменений. Применение остановлено" }
                }
            }
        }

        fun replace(
            path: Path,
            bytes: ByteArray,
            knownStaging: Path? = null,
            beforeMove: () -> Unit = {},
        ) {
            val permissions = if (Files.exists(path, NOFOLLOW_LINKS) &&
                Files.getFileStore(path).supportsFileAttributeView("posix")) {
                Files.getPosixFilePermissions(path)
            } else null
            val staging = if (knownStaging == null) Files.createTempFile(path.parent, ".heartbeat-", ".tmp")
                else Files.createFile(knownStaging)
            try {
                protect(staging, false)
                FileChannel.open(staging, WRITE).use { channel ->
                    val buffer = ByteBuffer.wrap(bytes)
                    while (buffer.hasRemaining()) channel.write(buffer)
                    channel.force(true)
                }
                if (permissions != null) Files.setPosixFilePermissions(staging, permissions)
                beforeMove()
                Files.move(staging, path, ATOMIC_MOVE, REPLACE_EXISTING)
                if (Files.getFileStore(path.parent).supportsFileAttributeView("posix")) {
                    FileChannel.open(path.parent, READ).use { it.force(true) }
                }
            } finally {
                Files.deleteIfExists(staging)
            }
        }

        /** Restore through a sibling so that a failed or interrupted copy cannot truncate the working file. */
        fun restore(source: Path, target: Path, beforeMove: () -> Unit = {}) {
            val staging = target.resolveSibling(".heartbeat-${UUID.randomUUID()}.tmp")
            var owned = true
            try {
                RecoveryFileCopy.copy(source, staging)
                if (Files.isWritable(staging)) FileChannel.open(staging, WRITE, NOFOLLOW_LINKS).use { it.force(true) }
                copyAttributes(source, staging)
                beforeMove()
                Files.move(staging, target, ATOMIC_MOVE, REPLACE_EXISTING)
                if (Files.getFileStore(target.parent).supportsFileAttributeView("posix")) {
                    FileChannel.open(target.parent, READ).use { it.force(true) }
                }
            } catch (collision: FileAlreadyExistsException) {
                owned = false
                throw collision
            } finally {
                if (owned) Files.deleteIfExists(staging)
            }
        }

        fun read(path: Path): String? = if (Files.exists(path, NOFOLLOW_LINKS)) {
            check(Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) <= ConfigurationContentLimit)
            encode(readBytes(path, ConfigurationContentLimit))
        } else null

        fun readBytes(path: Path, maximum: Int): ByteArray =
            Files.newInputStream(path, NOFOLLOW_LINKS).use { input ->
                input.readNBytes(maximum + 1).also {
                    check(it.size <= maximum) { "Файл слишком большой для безопасной операции" }
                }
            }

        fun portable(path: Path): String = path.joinToString("/") { it.toString() }

        fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

        fun decode(value: String): ByteArray = Base64.getDecoder().decode(value)

        fun protect(path: Path, directory: Boolean) {
            if (Files.getFileStore(path).supportsFileAttributeView("posix")) {
                val permissions = PosixFilePermissions.fromString(if (directory) "rwx------" else "rw-------")
                Files.setPosixFilePermissions(path, permissions)
            }
        }

        fun copyAttributes(source: Path, target: Path) {
            if (Files.getFileStore(source).supportsFileAttributeView("posix")) {
                val permissions = Files.getPosixFilePermissions(source, NOFOLLOW_LINKS)
                if (permissions != Files.getPosixFilePermissions(target, NOFOLLOW_LINKS)) {
                    Files.setPosixFilePermissions(target, permissions)
                }
            }
            val modified = Files.getLastModifiedTime(source, NOFOLLOW_LINKS)
            if (modified != Files.getLastModifiedTime(target, NOFOLLOW_LINKS)) {
                Files.setLastModifiedTime(target, modified)
            }
        }

        fun removeTree(path: Path) {
            if (!Files.exists(path, NOFOLLOW_LINKS)) return
            Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    // Windows junctions may appear as directories. Never recurse into their targets.
                    if (dir.toRealPath() != dir) {
                        Files.delete(dir)
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    Files.delete(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(dir: Path, error: java.io.IOException?): FileVisitResult {
                    if (error != null) throw error
                    Files.delete(dir)
                    return FileVisitResult.CONTINUE
                }
            })
        }
    }

    private inner class WorkspacePaths {

        private val globallyExcluded = setOf(".git", ".gradle", ".kotlin", ".idea", "build", "node_modules", ".tmp")
        val marker = ".heartbeat-owner.json"

        fun checkIncluded(names: Set<String>, excluded: Set<String>) {
            for (name in names) {
                check(Hypothesis.filePath(name) == name) { "Недопустимый путь к файлу гипотезы." }
                check(!isExcluded(Path.of(name), excluded)) { "Файл гипотезы исключён из снимка проекта." }
            }
        }

        @Volatile
        private var cached = SnapshotExclusions(setOf())

        fun isExcluded(relative: Path, configured: Set<String>, directory: Boolean = false): Boolean {
            val path = io.portable(relative)
            val privatePath = path == ".heartbeat/private" || path.startsWith(".heartbeat/private/")
            if (privatePath || relative.any { it.toString() in globallyExcluded }) return true
            return configured.isNotEmpty() && matchesExclusion(path, configured, directory)
        }

        private fun matchesExclusion(path: String, configured: Set<String>, directory: Boolean): Boolean {
            val matcher = cached.takeIf { it.rules == configured }
                ?: SnapshotExclusions(configured).also { cached = it }
            return matcher.excludes(path, directory)
        }

        fun temporaryBase(root: String?): Path {
            val configured = configuredRoot()
            val project = root?.let { Path.of(it).toRealPath() }
            if (project == null) return configured
            val outside = !configured.startsWith(project)
            val sameVolume = configured.fileSystem.separator == "\\" ||
                outside && Files.getFileStore(configured) == Files.getFileStore(project)
            return if (outside && sameVolume) configured else siblingBase(project) ?: configured.also {
                check(outside) { "Не удалось разместить журнал вне проекта." }
            }
        }

        private fun siblingBase(project: Path): Path? {
            val sibling = project.parent?.resolve(JournalDirectory)
            if (sibling != null && !sibling.startsWith(project) && !Files.isSymbolicLink(sibling)) {
                val base = runCatching { Files.createDirectories(sibling).toRealPath() }.getOrNull()
                if (base == sibling && Files.isWritable(base)) return base
            }
            return null
        }

        fun owned(folder: String): Path {
            val path = Path.of(folder).toAbsolutePath().normalize()
            check(path.fileName.toString().startsWith("heartbeat-skill-") && !Files.isSymbolicLink(path))
            val parent = checkNotNull(path.parent).toRealPath()
            check(parent == configuredRoot() ||
                parent.fileName.toString() == JournalDirectory)
            check(Files.isDirectory(path, NOFOLLOW_LINKS) && journal(path).owner.isNotBlank())
            return path
        }

        private fun configuredRoot(): Path = temporaryRoot.toAbsolutePath().normalize().also {
            Files.createDirectories(it)
        }.toRealPath()

        fun journal(folder: Path): WorkspaceJournalEntity {
            val file = folder.resolve(marker)
            check(Files.isRegularFile(file, NOFOLLOW_LINKS) && !Files.isSymbolicLink(file))
            check(Files.size(file) <= JournalContentLimit)
            val content = io.readBytes(file, JournalContentLimit).toString(Charsets.UTF_8)
            val value = Json.decodeFromString<WorkspaceJournalEntity>(content)
            UUID.fromString(value.owner)
            check(value.changes.size <= ConfigurationFileLimit)
            checkIncluded(value.changes.keys, value.excluded.toSet())
            value.changes.entries.forEachIndexed { index, (name, change) ->
                check(change.staging == null || change.staging == stagingName(name, value.owner, index))
            }
            check(value.directories.all { directory -> value.changes.keys.any { it.startsWith("$directory/") } })
            return value
        }

        fun writeJournal(folder: Path, value: WorkspaceJournalEntity) =
            io.replace(folder.resolve(marker), Json.encodeToString(value).toByteArray())

        fun stagingName(name: String, owner: String, index: Int): String =
            io.portable(Path.of(name).resolveSibling(".heartbeat-$owner-$index.tmp"))

        fun stagingTarget(root: Path, name: String): Path {
            val relative = Path.of(name)
            check(!relative.isAbsolute && relative.normalize() == relative && relative.none { it.toString() == ".." })
            check(relative.fileName.toString().matches(Regex("\\.heartbeat-[a-f0-9-]+-[0-9]+\\.tmp")))
            var path = root
            relative.forEach { part ->
                path = path.resolve(part)
                check(!Files.isSymbolicLink(path))
            }
            return path
        }

        fun safeTarget(root: Path, name: String): Path {
            check(Hypothesis.filePath(name) == name)
            val path = root.resolve(name)
            var parent: Path? = path
            while (parent != null && parent != root) {
                check(!Files.isSymbolicLink(parent)) { "Символические ссылки не поддерживаются" }
                parent = parent.parent
            }
            check(!Files.exists(path, NOFOLLOW_LINKS) || Files.isRegularFile(path, NOFOLLOW_LINKS))
            return path
        }
    }

    private inner class WorkspaceSnapshots {

        suspend fun verifyAppliedBaseline(root: Path, value: WorkspaceJournalEntity) {
            if (value.isWorktreeApplication()) return
            val overrides = value.changes.mapKeys { root.resolve(it.key) }.mapValues { it.value.before }
            val directories = value.directories.map { root.resolve(it) }.toSet()
            val expected = value.applicationBaseline ?: value.fingerprint
            check(digest(root, overrides, directories, excluded = value.excluded.toSet()) == expected) {
                "Посторонние изменения в рабочей папке. Применение не подтверждено"
            }
        }

        // Compare the entire working tree with the original before evaluating it. Mask only the
        // individual verified paths, never a subtree: unreported siblings must still affect the digest.
        suspend fun verifyTrialBaseline(root: Path, backup: Path, value: WorkspaceJournalEntity) {
            val configuration = value.changes.mapKeys { root.resolve(it.key) }.mapValues { it.value.before }
            val added = value.directories.mapTo(mutableSetOf()) { root.resolve(it) }
            val originals = mutableMapOf<Path, Path>()
            for ((name, edit) in value.edits) {
                val relative = Path.of(name)
                val file = root.resolve(relative)
                if (edit.before == null) added.add(file) else originals[file] = backup.resolve(relative)
                for (parent in generateSequence(relative.parent) { it.parent }) {
                    val original = backup.resolve(parent)
                    val current = root.resolve(parent)
                    when {
                        Files.notExists(original, NOFOLLOW_LINKS) -> {
                            if (Files.isDirectory(current, NOFOLLOW_LINKS)) added.add(current)
                        }
                        edit.before != null && edit.after == null && Files.notExists(current, NOFOLLOW_LINKS) ->
                            originals[current] = original
                    }
                }
            }
            check(digest(root, configuration, added, originals, value.excluded.toSet()) == value.fingerprint) {
                val files = runCatching { unconfirmedChanges(root, backup, value) }.getOrDefault(listOf())
                val suffix = files.takeIf { it.isNotEmpty() }
                    ?.joinToString(prefix = " Файлы: ", postfix = ".")
                    .orEmpty()
                "Были внесены изменения в папку проекта. Дальнейшая работа приостановлена.$suffix"
            }
        }

        /**
         * Lists the paths that explain a digest mismatch. The run is already failing here, so an
         * extra tree walk is worth the actionable diagnostic instead of a generic rejection.
         */
        private suspend fun unconfirmedChanges(
            root: Path,
            backup: Path,
            value: WorkspaceJournalEntity,
        ): List<String> {
            val reported = buildSet {
                addAll(value.edits.keys)
                addAll(value.changes.keys)
                addAll(value.omitted)
            }
            val ignoredDirectories = value.directories.map { Path.of(it) }
            fun ignored(relative: String): Boolean {
                if (relative in reported) return true
                val path = Path.of(relative)
                return ignoredDirectories.any { path.startsWith(it) } ||
                    relative.none(Char::isISOControl) && paths.isExcluded(path, value.excluded.toSet())
            }
            val current = tree(root, value.excluded.toSet()).asSequence()
                .filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }
                .map { io.portable(root.relativize(it)) }
                .filterNot { ignored(it) }
                .toSet()
            val original = tree(backup, value.excluded.toSet()).asSequence()
                .filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }
                .map { io.portable(backup.relativize(it)) }
                .toSet()
            return (current + original).sorted().mapNotNull { relative ->
                val before = backup.resolve(relative)
                val after = root.resolve(relative)
                val changed = when {
                    !Files.exists(before, NOFOLLOW_LINKS) || !Files.exists(after, NOFOLLOW_LINKS) -> true
                    else -> Files.mismatch(before, after) != -1L
                }
                relative.takeIf { changed }
            }.take(UnconfirmedFileLimit)
        }

        fun checkChanges(root: Path, changes: Map<String, WorkspaceJournalEntity.Change>, after: Boolean) {
            changes.forEach { (name, change) ->
                check(io.read(paths.safeTarget(root, name)) == if (after) change.after else change.before) {
                    "Конфликт изменений. Применение не подтверждено"
                }
            }
        }

        suspend fun digest(
            root: Path,
            overrides: Map<Path, String?> = mapOf(),
            added: Set<Path> = setOf(),
            originals: Map<Path, Path> = mapOf(),
            excluded: Set<String> = setOf(),
        ): String {
            check(Files.isDirectory(root, NOFOLLOW_LINKS))
            val hash = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(HashBufferSize)
            // Reinsert preimages of removed files when comparing against the pre-application tree.
            val entries = tree(root, excluded).toSortedSet()
            entries.addAll(overrides.keys)
            entries.addAll(originals.keys)
            entries.forEach { file ->
                currentCoroutineContext().ensureActive()
                if (file in added || file in overrides && overrides[file] == null) return@forEach
                val source = originals[file] ?: file
                hash.update(root.relativize(file).toString().toByteArray())
                hash.update(0.toByte())
                check(!Files.isSymbolicLink(file)) { "Символические ссылки не поддерживаются" }
                if (file in overrides || Files.isRegularFile(source, NOFOLLOW_LINKS)) {
                    hash.update(1.toByte())
                    hashContents(source, overrides[file], hash, buffer)
                } else {
                    check(Files.isDirectory(source, NOFOLLOW_LINKS)) { "Неподдерживаемый тип файла" }
                    hash.update(2.toByte())
                }
                hash.update(0.toByte())
            }
            return HexFormat.of().formatHex(hash.digest())
        }

        private suspend fun hashContents(file: Path, before: String?, hash: MessageDigest, buffer: ByteArray) {
            if (before != null) {
                hash.update(io.decode(before))
            } else {
                Files.newInputStream(file, NOFOLLOW_LINKS).use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        hash.update(buffer, 0, size)
                    }
                }
            }
        }

        /** Reading file names does not allocate a recovery snapshot. */
        suspend fun fileIndex(root: Path, excluded: Set<String>): List<String> {
            val files = mutableListOf<String>()
            walk(root, excluded, strict = false) { file, attributes ->
                if (!attributes.isRegularFile) return@walk
                val relative = root.relativize(file)
                if (relative.any { sensitiveName(it.toString()) }) return@walk
                val name = io.portable(relative)
                if (name.none(Char::isISOControl)) files.add(name)
            }
            files.sort()
            return files
        }

        suspend fun tree(root: Path, excluded: Set<String> = setOf(), strict: Boolean = false): List<Path> {
            val result = mutableListOf<Path>()
            walk(root, excluded, strict) { file, _ -> result.add(file) }
            return result.sorted()
        }

        suspend fun walk(
            root: Path,
            excluded: Set<String>,
            strict: Boolean = false,
            relativeTo: Path = root,
            visit: (Path, BasicFileAttributes) -> Unit,
        ) {
            val context = currentCoroutineContext()
            Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(directory: Path, attributes: BasicFileAttributes): FileVisitResult {
                    context.ensureActive()
                    val relative = relativeTo.relativize(directory)
                    if (directory != relativeTo && paths.isExcluded(relative, excluded, directory = true)) {
                        check(!strict) { "В копии появилась посторонняя папка." }
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    visit(directory, attributes)
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                    context.ensureActive()
                    if (!paths.isExcluded(relativeTo.relativize(file), excluded)) visit(file, attributes)
                    else check(!strict) { "В копии появился посторонний файл." }
                    return FileVisitResult.CONTINUE
                }
            })
        }

        /** Match the backup projection, including empty folders and file modes. Never skip extra copy entries. */
        suspend fun repairManifest(directory: Path, lease: CopyLease): Map<String, String> {
            val copy = directory != lease.source
            val posix = Files.getFileStore(directory).supportsFileAttributeView("posix")
            val unix = "unix" in directory.fileSystem.supportedFileAttributeViews()
            val hash = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(HashBufferSize)
            return buildMap {
                for (file in tree(directory, lease.excluded, strict = copy)) {
                    currentCoroutineContext().ensureActive()
                    val relative = directory.relativize(file)
                    val name = io.portable(relative)
                    check(!Files.isSymbolicLink(file))
                    if (name in lease.omitted || relative.any { sensitiveName(it.toString()) }) {
                        check(!copy)
                        continue
                    }
                    val mode = if (posix) {
                        PosixFilePermissions.toString(Files.getPosixFilePermissions(file, NOFOLLOW_LINKS))
                    } else ""
                    if (Files.isDirectory(file, NOFOLLOW_LINKS)) {
                        if (copy && posix) check(mode == "rwx------")
                        put(name, "directory")
                    } else {
                        check(Files.isRegularFile(file, NOFOLLOW_LINKS))
                        if (copy && unix) check(Files.getAttribute(file, "unix:nlink", NOFOLLOW_LINKS) == 1)
                        hashContents(file, null, hash, buffer)
                        put(name, mode + ":" + HexFormat.of().formatHex(hash.digest()))
                    }
                }
            }
        }

        /** All files that differ from the baseline, including files the agent did not report. */
        suspend fun changedPaths(
            root: Path,
            backup: Path,
            excluded: Set<String>,
            omitted: Set<String>,
        ): List<String> {
            val current = tree(root, excluded).asSequence()
                .filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }
                .map { io.portable(root.relativize(it)) }
                .toSet()
            val original = tree(backup, excluded).asSequence()
                .filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }
                .map { io.portable(backup.relativize(it)) }
                .toSet()
            return (current + original).sorted().filter { relative ->
                val path = Path.of(relative)
                if (relative in omitted || path.any { sensitiveName(it.toString()) }) return@filter false
                val before = backup.resolve(relative)
                val after = root.resolve(relative)
                !Files.exists(before, NOFOLLOW_LINKS) || !Files.exists(after, NOFOLLOW_LINKS) ||
                    Files.mismatch(before, after) != -1L
            }
        }

        suspend fun backup(source: Path, target: Path, excluded: Set<String> = setOf()): Set<String> {
            val omitted = mutableSetOf<String>()
            val posix = Files.getFileStore(source).supportsFileAttributeView("posix")
            val buffer = CharArray(HashBufferSize)
            walk(source, excluded) { file, attributes ->
                check(!attributes.isSymbolicLink) { "Символические ссылки не поддерживаются" }
                val relative = source.relativize(file)
                if (relative.any { sensitiveName(it.toString()) }) return@walk
                val copy = target.resolve(relative)
                if (attributes.isDirectory) {
                    Files.createDirectories(copy)
                    io.protect(copy, true)
                } else {
                    check(attributes.isRegularFile)
                    if (hasSecrets(file, buffer)) {
                        omitted.add(io.portable(relative))
                        return@walk
                    }
                    RecoveryFileCopy.copy(file, copy)
                    if (posix) Files.setPosixFilePermissions(copy, Files.getPosixFilePermissions(file, NOFOLLOW_LINKS))
                    Files.setLastModifiedTime(copy, attributes.lastModifiedTime())
                }
            }
            return omitted
        }

        // Bound memory even for large assets. Keep enough context for every credential prefix and
        // minimum token length, including a separator spanning multiple whitespace-only chunks.
        private fun hasSecrets(file: Path, buffer: CharArray): Boolean {
            Files.newInputStream(file, NOFOLLOW_LINKS).reader().use { reader ->
                var carry = ""
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) return false
                    val text = carry + String(buffer, 0, count)
                    if (containsSecrets(text)) return true
                    carry = if (text.length > SecretContext) {
                        text.replace(RepeatedWhitespace, " ").takeLast(SecretContext)
                    } else text.takeLast(SecretContext)
                }
            }
        }
    }

    private inner class WorkspaceViews {

        suspend fun openTrial(
            owner: Path,
            journal: WorkspaceJournalEntity,
            files: Map<String, String?>,
            onPreparing: (String) -> Unit,
            implementation: Map<String, WorkspaceJournalEntity.Change> = mapOf(),
            savedReview: Boolean = false,
        ): WorkspaceDataSource.Trial {
            val root = Path.of(checkNotNull(journal.root))
            val excluded = journal.excluded.toSet()
            validate(files)
            paths.checkIncluded(files.keys, excluded)
            check(executionFingerprint(root.toString(), journal.fingerprint) == journal.fingerprint) {
                "Рабочая папка изменилась."
            }
            check(owner !in activeViews.keys)
            // Saved reviews never install edits in the checkout. Keep the owning run journal intact.
            if (!savedReview && journal.reviewId == null) paths.writeJournal(owner, journal.copy(operation = "trial"))
            val original = artifacts.settings(root, files.keys)
            check(original.keys == files.keys) { "Недоступен исходный файл настроек." }
            val mounted = if (worktrees[root] != null) {
                ExecutionView.open(root, owner, excluded, linked = true)
            } else openView(root, owner, excluded)
            val view = mounted ?: run {
                check(root.fileSystem.separator != "\\") { "Не удалось подключить временную папку CfAPI." }
                onPreparing("unionfs недоступен. Создаём отдельную копию проекта.")
                materialize(root, owner, excluded)
            }
            activeViews[owner] = view
            if (mounted != null) {
                val provider = if (mounted is CloudFilesView) "CfAPI" else "unionfs"
                onPreparing("Виртуальная папка · $provider")
            }
            val directory = view.directory
            check(directory.startsWith(owner) && directory != owner && directory.toRealPath() == directory)
            if (worktrees[root] != null) {
                check(Files.isDirectory(directory.resolve(".git"), NOFOLLOW_LINKS)) {
                    "Не удалось изолировать Git для прогона."
                }
            }
            installTrialFiles(view, files, implementation)
            return ViewTrial(owner, root, view, files, excluded, original).also { activeTrials[owner] = it }
        }

        private fun installTrialFiles(
            view: ExecutionView,
            files: Map<String, String?>,
            implementation: Map<String, WorkspaceJournalEntity.Change>,
        ) {
            val directory = view.directory
            // CfAPI reserves these names for local writes. A deleted setting is absent from the start.
            if (view is CloudFilesView) view.prepareSettings(files.keys + implementation.keys)
            implementation.forEach { (name, change) ->
                val target = paths.safeTarget(directory, name)
                if (change.after == null) {
                    Files.deleteIfExists(target)
                } else {
                    Files.createDirectories(target.parent)
                    io.replace(target, io.decode(change.after))
                }
            }
            files.forEach { (name, text) ->
                val target = paths.safeTarget(directory, name)
                if (text == null) {
                    if (view !is CloudFilesView) Files.delete(target)
                } else {
                    Files.createDirectories(target.parent)
                    io.replace(target, text.toByteArray())
                }
            }
            check(artifacts.settings(directory, files.keys) == files) { "Не удалось установить настройки гипотезы." }
        }

        /** Without a mount driver do one independent copy. Never run an isolated worker in the source folder. */
        private suspend fun materialize(source: Path, owner: Path, excluded: Set<String>): ExecutionView {
            val destination = Files.createDirectory(owner.resolve("copy"))
            val posix = Files.getFileStore(source).supportsFileAttributeView("posix")
            suspend fun copy(from: Path, to: Path, skip: Set<String>) {
                snapshots.walk(from, skip) { file, attrs ->
                    val target = to.resolve(from.relativize(file))
                    when {
                        attrs.isDirectory -> Files.createDirectories(target)
                        attrs.isRegularFile -> {
                            RecoveryFileCopy.copy(file, target)
                            if (posix) Files.setPosixFilePermissions(target, Files.getPosixFilePermissions(file))
                            Files.setLastModifiedTime(target, attrs.lastModifiedTime())
                        }
                        else -> error("Символические ссылки не поддерживаются в копии проекта.")
                    }
                }
            }
            if (worktrees[source] != null) GitWorktrees.privateGit(source, destination)
            copy(source, destination, excluded)
            val git = source.resolve(".git")
            if (Files.isDirectory(git, NOFOLLOW_LINKS)) copy(git, destination.resolve(".git"), setOf())
            return object : ExecutionView {
                override val directory = destination
                override fun changes(includeDirectory: (Path) -> Boolean): Set<Path>? = null
                override fun close() = Unit
            }
        }

        fun discardView(owner: Path) {
            activeTrials.remove(owner)
            val view = activeViews[owner] ?: return discardOrphans(owner)
            if (view is CloudFilesView) {
                retireCloudRoot(view.directory)
            } else {
                view.close()
                UnionView.detach(owner)
                for (name in listOf("upper", "copy")) retire(owner.resolve(name))
            }
            activeViews.remove(owner, view)
        }

        private fun retire(path: Path) {
            if (Files.notExists(path, NOFOLLOW_LINKS)) return
            val key = path.directoryKey() ?: return io.removeTree(path)
            val retired = moveToRetired(path)
            if (retired == null) {
                io.removeTree(path)
            } else {
                ViewCleanup.schedule(retired, cleanupExecutor) {
                    check(retired.directoryKey() == key) { "Временная папка заменена перед удалением." }
                    io.removeTree(retired)
                }
            }
        }

        private fun moveToRetired(path: Path): Path? = try {
            Files.move(path, path.resolveSibling("retired-" + UUID.randomUUID()), ATOMIC_MOVE)
        } catch (_: java.io.IOException) {
            null
        }

        fun discardOrphans(owner: Path) {
            if (owner.fileSystem.separator == "\\") {
                for (dir in CloudFilesView.roots(owner)) {
                    if (ViewCleanup.removing(dir) || Files.notExists(dir, NOFOLLOW_LINKS)) continue
                    retireCloudRoot(dir)
                }
            } else {
                UnionView.detach(owner)
                for (name in listOf("upper", "copy")) io.removeTree(owner.resolve(name))
            }
        }

        private fun retireCloudRoot(dir: Path) {
            val key = checkNotNull(dir.directoryKey()) { "Не удалось подтвердить временную папку CfAPI." }
            val unregister = CloudFilesView.prepareDetach(dir)
            ViewCleanup.schedule(dir, cleanupExecutor) {
                check(dir.directoryKey() == key) { "Папка CfAPI заменена перед снятием регистрации." }
                unregister()
                check(dir.directoryKey() == key) { "Папка CfAPI заменена перед удалением." }
                io.removeTree(dir)
            }
        }
    }

    private inner class ViewTrial(
        private val owner: Path,
        private val source: Path,
        private val view: ExecutionView,
        private val files: Map<String, String?>,
        private val excluded: Set<String>,
        private val original: Map<String, String?>,
    ) : WorkspaceDataSource.Trial {

        override val directory = view.directory.toString()
        override val sourceDirectory = source.toString()
        private val edits = ConcurrentHashMap.newKeySet<Path>()
        private var previewChanges = setOf<Path>()
        private var lastPreview: ExecutionResult.Artifacts? = null

        override suspend fun edited(paths: Set<String>) {
            paths.mapTo(edits) { Path.of(it) }
        }

        override suspend fun originalTest(path: String): String? = withContext(ioDispatcher) {
            if (isTestPath(path)) source.checkText(path) else null
        }

        override suspend fun compareCopy(directory: String): ExecutionResult.Artifacts = withContext(ioDispatcher) {
            val copy = Path.of(directory)
            val lease = checkNotNull(copies[copy])
            check(lease.source == view.directory && copy.directoryKey() == lease.key)
            val names = snapshots.changedPaths(copy, view.directory, lease.excluded, lease.omitted)
            check(names.none { it in files || it.substringAfterLast('/') in setOf("AGENTS.md", "SKILL.md") })
            artifacts.capture(copy, view.directory, mapOf(), names)
        }

        private suspend fun changes(): Set<Path>? {
            val context = currentCoroutineContext()
            return view.changes { relative ->
                // The preview watcher is cancelled before final capture. Stop its scan at the next folder.
                context.ensureActive()
                relative.toString().isEmpty() || !paths.isExcluded(relative, excluded, directory = true)
            }
        }

        private suspend fun changedNames(): Collection<String> {
            val changed = changes()
            return if (changed == null) snapshots.changedPaths(view.directory, source, excluded, setOf())
            else candidates(changed + edits)
        }

        override suspend fun capture(): ExecutionResult.Artifacts = withContext(ioDispatcher) {
            read(changedNames())
        }

        override suspend fun captureAfterAssessment(
            original: ExecutionResult.Artifacts,
        ): ExecutionResult.Artifacts = withContext(ioDispatcher) {
            if (original.omittedFiles) return@withContext read(changedNames())
            // A judge may create a private test project alongside the checkout. Never remove it or publish
            // its files. Keep checking all original paths, including additions to existing source trees.
            val protectedRoots = (original.changedFiles + files.keys).mapTo(mutableSetOf()) { Path.of(it).getName(0) }
            val scratch = mutableMapOf<Path, Boolean>()
            val names = changedNames().filterNot { name ->
                val relative = Path.of(name)
                val top = relative.getName(0)
                relative.nameCount > 1 && top !in protectedRoots && scratch.getOrPut(top) {
                    Files.notExists(source.resolve(top), NOFOLLOW_LINKS) &&
                        Files.isDirectory(view.directory.resolve(top), NOFOLLOW_LINKS)
                }
            }
            read((names + original.changedFiles).toSortedSet())
        }

        override suspend fun captureAll() = capture()
        override suspend fun captureRecorded() = capture()
        override suspend fun markRestore() = Unit

        override suspend fun preview(refresh: Boolean): ExecutionResult.Artifacts? = withContext(ioDispatcher) {
            runCatching {
                if (refresh) previewChanges = changes().orEmpty()
                val candidates = candidates(previewChanges + edits)
                if (candidates.isEmpty()) return@runCatching null
                read(candidates).takeUnless { it == lastPreview }?.also { lastPreview = it }
            }.rethrowCancellation().getOrNull()
        }

        private suspend fun read(names: Collection<String>): ExecutionResult.Artifacts {
            check(activeViews[owner] === view && view.directory.toRealPath() == view.directory)
            val report = artifacts.capture(view.directory, source, files, names.filterNot(::isDeferredFile))
            check(report.configurationBefore == original) { "Файлы гипотезы изменены в исходном проекте." }
            return report
        }

        /** Only a directory deletion or rename needs enumeration under that affected path. */
        private suspend fun candidates(changes: Set<Path>): Set<String> {
            val names = sortedSetOf<String>()
            for (path in changes) {
                currentCoroutineContext().ensureActive()
                val invalid = path.root != null || path.toString().isBlank() || path != path.normalize()
                if (invalid || path.startsWith("..") || paths.isExcluded(path, excluded)) continue
                names.add(io.portable(path))
                for (base in listOf(source, view.directory)) {
                    val entry = base.resolve(path)
                    if (!Files.isDirectory(entry, NOFOLLOW_LINKS)) continue
                    check(entry.toRealPath().startsWith(base))
                    snapshots.walk(entry, excluded, relativeTo = base) { child, attrs ->
                        if (attrs.isRegularFile) names.add(io.portable(base.relativize(child)))
                    }
                }
            }
            return names
        }
    }

    private inner class ProjectTrial(
        private val owner: Path,
        override val directory: String,
        private val files: Map<String, String?>,
    ) : WorkspaceDataSource.Trial {

        private val root = Path.of(directory)
        private val edits = CheckoutEdits(owner, root)
        private var baselineStamps: Map<String, FileStamp>? = null
        private var observed = mapOf<String, FileStamp?>()

        override suspend fun edited(paths: Set<String>): Unit = withContext(ioDispatcher) {
            edits.record(paths)
        }

        override suspend fun originalTest(path: String): String? = withContext(ioDispatcher) {
            val value = paths.journal(owner)
            check(value.operation == "trial" && value.root == directory)
            val baseline = owner.resolve("baseline")
            if (path in value.omitted || !isTestPath(path)) null else baseline.checkText(path)
        }

        override suspend fun compareCopy(directory: String): ExecutionResult.Artifacts = withContext(ioDispatcher) {
            val copy = Path.of(directory)
            val lease = checkNotNull(copies[copy]) { "Проверочная копия больше недоступна." }
            val value = paths.journal(owner)
            check(lease.source == root && value.root == this@ProjectTrial.directory && value.operation == "trial")
            check(copy.directoryKey() == lease.key)
            check(snapshots.tree(copy, lease.excluded).all {
                Files.isRegularFile(it, NOFOLLOW_LINKS) || Files.isDirectory(it, NOFOLLOW_LINKS)
            }) { "В проверочной копии обнаружены недопустимые файлы." }
            snapshots.verifyTrialBaseline(root, owner.resolve("baseline"), value)
            check(artifacts.settings(root, files.keys) == files) { "Изменены условия проверки." }
            val names = snapshots.changedPaths(copy, root, lease.excluded, lease.omitted)
            check(names.none { it in files || it.substringAfterLast('/') in setOf("AGENTS.md", "SKILL.md") }) {
                "В проверочной копии изменены инструкции агента."
            }
            artifacts.capture(copy, root, mapOf(), names)
        }

        override suspend fun repairSources(
            directory: String,
            paths: Set<String>,
        ): Map<String, String>? = withContext(ioDispatcher) {
            runCatching {
                val selected = paths.toSet()
                require(selected.size in 1..RepairSourceLimit && selected.all(::repairable))
                val copy = Path.of(directory)
                val lease = checkedLease(copy)
                val journal = this@WorkspaceDataSourceImpl.paths.journal(owner)
                check(journal.root == this@ProjectTrial.directory && journal.operation == "trial")
                check(journal.excluded.toSet() == lease.excluded && journal.omitted == lease.omitted)
                check(lease.repair.get() == null)
                val manifest = snapshots.repairManifest(root, lease)
                check(manifest == snapshots.repairManifest(copy, lease))
                val original = readArtifacts()
                check(original.changedFiles.containsAll(selected) && !original.omittedFiles && !original.compactOmitted)
                val sources = selected.associateWith { path ->
                    checkNotNull(copy.checkText(path)).also { check(it == root.checkText(path)) }
                }
                val receipt = RepairReceipt(this@ProjectTrial, sources, journal, manifest, original)
                check(lease.repair.compareAndSet(null, receipt))
                sources.toMap()
            }.rethrowCancellation().getOrNull()
        }

        override suspend fun repairCopy(
            directory: String,
            expected: Map<String, String>,
            replacements: Map<String, String>,
        ): ExecutionResult.Artifacts? = withContext(ioDispatcher) {
            runCatching {
                val copy = Path.of(directory)
                val lease = checkedLease(copy)
                val receipt = checkNotNull(lease.repair.get())
                check(receipt.trial === this@ProjectTrial && receipt.consumed.compareAndSet(false, true))
                val changes = checkedReplacements(receipt, expected.toMap(), replacements.toMap())
                check(receipt.manifest == snapshots.repairManifest(copy, lease))
                verifyOriginal(receipt, lease)
                val updated = installReplacements(copy, lease, receipt, changes)
                check(snapshots.repairManifest(copy, lease) == updated)
                if (!receipt.journal.transactional) check(compareCopy(directory).changedFiles.toSet() == changes.keys)
                val result = artifacts.captureAll(copy, owner.resolve("baseline"), files, receipt.journal)
                check(!result.omittedFiles && !result.compactOmitted)
                check(result.configurationBefore == receipt.original.configurationBefore)
                check(result.changedFiles.toSet() == receipt.original.changedFiles.toSet())
                verifyOriginal(receipt, lease)
                check(checkedLease(copy) === lease && snapshots.repairManifest(copy, lease) == updated)
                result
            }.rethrowCancellation().getOrNull()
        }

        /** Validate all replacement bytes and preimages before the first write. */
        private fun checkedReplacements(
            receipt: RepairReceipt,
            expected: Map<String, String>,
            replacements: Map<String, String>,
        ): Map<String, ByteArray> {
            check(expected.keys == replacements.keys && expected.size in 1..RepairFileLimit)
            val baseline = owner.resolve("baseline")
            return replacements.mapValues { (path, text) ->
                val original = receipt.sources.getValue(path)
                check(original == expected[path] && original != text)
                check(text.length <= RepairReplacementBytes && text.isNotBlank() && '\u0000' !in text)
                check(!containsSecrets(text) && baseline.checkText(path) != text)
                text.encodeToByteArray(throwOnInvalidSequence = true).also { check(it.size <= RepairReplacementBytes) }
            }
        }

        private suspend fun installReplacements(
            copy: Path,
            lease: CopyLease,
            receipt: RepairReceipt,
            changes: Map<String, ByteArray>,
        ): Map<String, String> {
            val expected = receipt.manifest.toMutableMap()
            for ((path, bytes) in changes) {
                currentCoroutineContext().ensureActive()
                io.replace(copy.resolve(path), bytes) {
                    check(checkedLease(copy) === lease && copy.checkText(path) == receipt.sources.getValue(path))
                }
                val mode = receipt.manifest.getValue(path).substringBefore(':')
                val hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
                expected[path] = "$mode:$hash"
            }
            return expected
        }

        private fun checkedLease(copy: Path): CopyLease {
            val lease = checkNotNull(copies[copy])
            check(lease.source == root && root.toRealPath() == root && copy.directoryKey() == lease.key)
            return lease
        }

        private suspend fun verifyOriginal(receipt: RepairReceipt, lease: CopyLease) {
            check(receipt.journal == paths.journal(owner))
            check(receipt.manifest == snapshots.repairManifest(root, lease))
            check(receipt.original == readArtifacts())
        }

        override suspend fun preview(refresh: Boolean): ExecutionResult.Artifacts? = withContext(ioDispatcher) {
            // Concurrent saves can temporarily move files. Retry on the next tick without failing the worker.
            runCatching {
                val value = paths.journal(owner)
                check(value.operation == "trial" && value.root == directory && root.toRealPath() == root)
                val backup = owner.resolve("baseline")
                val changes = if (refresh) changedFiles(backup, value) else observed
                if (refresh && changes == observed) return@runCatching null
                // Terminal and external edits are indistinguishable here. Never store them as edit receipts.
                val names = (value.edits.keys + changes.keys).filterNot(::isDeferredFile).sorted()
                val result = artifacts.capture(root, backup, files, names)
                observed = changes
                result
            }.rethrowCancellation().getOrNull()
        }

        /** The backup preserves modification times. Only read file contents for candidate changes. */
        private suspend fun changedFiles(backup: Path, value: WorkspaceJournalEntity): Map<String, FileStamp?> {
            val excluded = value.excluded.toSet()
            val baseline = baselineStamps ?: buildMap {
                snapshots.walk(backup, excluded) { path, attributes ->
                    if (attributes.isRegularFile) {
                        val stamp = FileStamp(attributes.size(), attributes.lastModifiedTime())
                        put(io.portable(backup.relativize(path)), stamp)
                    }
                }
            }.also { baselineStamps = it }
            val deleted = baseline.keys.toMutableSet()
            val changes = mutableMapOf<String, FileStamp?>()
            snapshots.walk(root, excluded) { path, attributes ->
                if (!attributes.isRegularFile) return@walk
                val relative = root.relativize(path)
                val name = io.portable(relative)
                deleted.remove(name)
                val stamp = FileStamp(attributes.size(), attributes.lastModifiedTime())
                if (baseline[name] == stamp || name in files || name in value.omitted) return@walk
                if (isDeferredFile(name) || relative.any { sensitiveName(it.toString()) }) return@walk
                changes[name] = stamp
            }
            for (name in deleted) if (name !in files) changes[name] = null
            return changes
        }

        override suspend fun capture(): ExecutionResult.Artifacts = withContext(ioDispatcher) {
            readArtifacts()
        }

        override suspend fun captureRecorded(): ExecutionResult.Artifacts = withContext(ioDispatcher) {
            readArtifacts(requireReceipts = true)
        }

        override suspend fun captureAll(): ExecutionResult.Artifacts = withContext(ioDispatcher) {
            val value = paths.journal(owner)
            check(value.operation == "trial" && value.root == directory) {
                "Прерванное исполнение недоступно. Запустите серию заново."
            }
            artifacts.captureAll(root, owner.resolve("baseline"), files, value)
        }

        override suspend fun markRestore(): Unit = withContext(ioDispatcher) {
            val value = paths.journal(owner)
            paths.writeJournal(owner, value.copy(transactional = true))
        }

        private suspend fun readArtifacts(requireReceipts: Boolean = false): ExecutionResult.Artifacts {
            val value = paths.journal(owner)
            check(value.operation == "trial" && value.root == directory)
            val backup = owner.resolve("baseline")
            if (value.transactional && !requireReceipts) return artifacts.captureAll(root, backup, files, value)
            edits.verify(value)
            snapshots.verifyTrialBaseline(root, backup, value)
            val result = artifacts.capture(root, backup, files, value.edits.keys)
            edits.verify(value)
            return result
        }
    }

    /** Only paths attributed to completed editor operations may be undone. Never derive ownership from git status. */
    private inner class CheckoutEdits(private val owner: Path, private val root: Path) {

        private val backup = owner.resolve("baseline")

        fun record(changed: Set<String>) {
            val journal = paths.journal(owner)
            check(journal.operation == "trial" && journal.root == root.toString())
            val updated = journal.edits.toMutableMap()
            val failures = changed.mapNotNull { raw ->
                runCatching { recordOne(raw, journal, updated) }.rethrowCancellation().exceptionOrNull()
            }
            // Persist valid receipts even when the same tool reported another, out-of-bounds path.
            paths.writeJournal(owner, journal.copy(edits = updated))
            failures.firstOrNull()?.also { throw it }
        }

        @Suppress("ReturnCount") // Out-of-project, excluded and sensitive paths are intentionally skipped.
        private fun recordOne(
            raw: String,
            journal: WorkspaceJournalEntity,
            updated: MutableMap<String, WorkspaceJournalEntity.Edit>,
        ) {
            val file = root.resolve(raw).normalize()
            // The evaluator may write outside the project (temporary reports, caches). Such files
            // are not ours to restore and must not stop the run.
            if (!file.startsWith(root) || file == root) return
            val key = io.portable(root.relativize(file))
            if (key in journal.changes) return
            if (paths.isExcluded(Path.of(key), journal.excluded.toSet()) ||
                key in journal.omitted || Path.of(key).any { sensitiveName(it.toString()) }
            ) {
                return
            }
            val relative = checkedPath(key, journal)
            val before = stamp(backup.resolve(relative))
            val after = stamp(root.resolve(relative))
            updated[key] = WorkspaceJournalEntity.Edit(before, after)
        }

        private fun checkedPath(name: String, value: WorkspaceJournalEntity): Path {
            val relative = Path.of(name)
            check(!relative.isAbsolute && relative.normalize() == relative && name.isNotBlank())
            check(relative.none { it.toString() == ".." })
            check(!paths.isExcluded(relative, value.excluded.toSet())) {
                "Правка в исключённой папке. Запуск остановлен."
            }
            check(name !in value.omitted && relative.none { sensitiveName(it.toString()) })
            check(root.toRealPath() == root && Files.isDirectory(backup, NOFOLLOW_LINKS))
            var parent = root
            var original = backup
            for (part in relative) {
                parent = parent.resolve(part)
                original = original.resolve(part)
                check(!Files.isSymbolicLink(parent) && !Files.isSymbolicLink(original)) {
                    "Символическая ссылка в пути. Восстановление остановлено."
                }
            }
            return relative
        }

        private fun stamp(file: Path): String? {
            if (Files.notExists(file, NOFOLLOW_LINKS)) return null
            check(Files.isRegularFile(file, NOFOLLOW_LINKS))
            val hash = MessageDigest.getInstance("SHA-256")
            if (Files.getFileStore(file).supportsFileAttributeView("posix")) {
                hash.update(PosixFilePermissions.toString(Files.getPosixFilePermissions(file)).toByteArray())
            }
            Files.newInputStream(file, NOFOLLOW_LINKS).use { input ->
                val buffer = ByteArray(HashBufferSize)
                while (true) {
                    val size = input.read(buffer)
                    if (size < 0) break
                    hash.update(buffer, 0, size)
                }
            }
            return HexFormat.of().formatHex(hash.digest())
        }

        fun verify(value: WorkspaceJournalEntity) {
            value.edits.forEach { (name, edit) ->
                val relative = checkedPath(name, value)
                // The agent may already have undone a temporary test edit before returning its answer.
                val current = stamp(root.resolve(relative))
                val expected = current == edit.before || current == edit.after
                check(stamp(backup.resolve(relative)) == edit.before && expected) {
                    "Файл изменился после правки агента: $name. Проверьте рабочую папку."
                }
            }
        }

        fun restore(value: WorkspaceJournalEntity) {
            val conflicts = mutableListOf<String>()
            val parents = mutableSetOf<Path>()
            value.edits.forEach { (name, edit) ->
                val relative = checkedPath(name, value)
                val file = root.resolve(relative)
                val current = stamp(file)
                when {
                    stamp(backup.resolve(relative)) != edit.before -> conflicts.add(name)
                    current == edit.before -> Unit
                    current != edit.after -> conflicts.add(name)
                    else -> restoreFile(file, relative, edit)
                }
                generateSequence(relative.parent) { it.parent }.takeWhile {
                    Files.notExists(backup.resolve(it), NOFOLLOW_LINKS)
                }.forEach { parents.add(root.resolve(it)) }
            }
            parents.sortedByDescending { it.nameCount }.forEach { path ->
                if (Files.isDirectory(path, NOFOLLOW_LINKS)) Files.list(path).use { entries ->
                    if (entries.findAny().isEmpty) Files.delete(path)
                }
            }
            check(conflicts.isEmpty()) { "Сохранены сторонние изменения: ${conflicts.joinToString()}" }
        }

        private fun restoreFile(file: Path, relative: Path, edit: WorkspaceJournalEntity.Edit) {
            val original = backup.resolve(relative)
            check(stamp(file) == edit.after)
            if (edit.before == null) {
                Files.delete(file)
            } else {
                Files.createDirectories(file.parent)
                io.restore(original, file) {
                    check(stamp(file) == edit.after) { "Конфликт восстановления: $relative" }
                }
            }
        }
    }

    private inner class WorkspaceRecovery {

        @Suppress("ReturnCount", "LongMethod", "CyclomaticComplexMethod") // Keep, transactional and apply outcomes.
        suspend fun recover(
            folder: String,
            root: String,
            fingerprint: String,
            applied: Boolean,
            intermediate: Boolean,
        ) {
            val owner = paths.owned(folder)
            val value = paths.journal(owner)
            if (value.isView() && value.operation in setOf("run", "trial")) {
                check(value.fingerprint == fingerprint && value.root == root)
                if (value.operation == "run") return
                views.discardView(owner)
                paths.writeJournal(owner, value.copy(operation = "run"))
                return
            }
            check(value.root == root && value.fingerprint == fingerprint) { "Неизвестное состояние рабочей папки" }
            val directory = Path.of(root)
            check(directory.toRealPath() == directory) { "Рабочая папка была заменена." }
            if (value.keep && !intermediate) {
                // Finalization can run twice (trial and guard). Keep the decision until the guard is released.
                paths.writeJournal(
                    owner,
                    value.copy(
                        operation = "run",
                        edits = mapOf(),
                        changes = mapOf(),
                        directories = listOf(),
                    ),
                )
                return
            }
            if (value.operation == "run") {
                // No trial is installed while a saved assessment resumes or between repeats.
                // Even a transactional retry must not discard edits made outside an active trial.
                check(snapshots.digest(directory, excluded = value.excluded.toSet()) == fingerprint) {
                    "Проект изменён вне прогона. Посторонние правки сохранены."
                }
                return
            }
            if (value.transactional) {
                restoreAll(owner, directory, value)
                paths.writeJournal(
                    owner,
                    value.copy(operation = "run", edits = mapOf(), changes = mapOf(), directories = listOf()),
                )
                if (snapshots.digest(directory, excluded = value.excluded.toSet()) != fingerprint) {
                    error("Восстановление не подтверждено.${changedSuffix(owner, directory, value)}")
                }
                return
            }
            if (value.operation == "apply" && applied) {
                snapshots.checkChanges(directory, value.changes, true)
                snapshots.verifyAppliedBaseline(directory, value)
                return
            }
            if (value.operation == "trial") restoreTrial(owner, directory, value)
            else if (value.operation == "apply") undoConfiguration(directory, value)
            else check(value.operation == "run")
            if (value.isWorktreeApplication()) {
                snapshots.checkChanges(directory, value.changes, after = false)
                return
            }
            if (value.isView() && value.applicationBaseline == null && value.changes.isEmpty()) return
            val expected = value.applicationBaseline ?: fingerprint
            if (snapshots.digest(directory, excluded = value.excluded.toSet()) != expected) {
                error(
                    "Проект изменён вне прогона. Посторонние правки сохранены, запуск остановлен." +
                        changedSuffix(owner, directory, value),
                )
            }
            if (value.operation == "trial") {
                paths.writeJournal(owner, value.copy(operation = "run", edits = mapOf(), changes = mapOf(),
                    directories = listOf()))
            }
        }

        suspend fun forceRecover(folder: String, root: String, fingerprint: String) {
            val owner = paths.owned(folder)
            val value = paths.journal(owner)
            check(value.root == root && value.fingerprint == fingerprint) {
                "Состояние рабочей папки изменилось. Повторите проверку."
            }
            if (value.isView()) {
                recover(folder, root, fingerprint, applied = false, intermediate = false)
                return
            }
            val directory = Path.of(root)
            check(directory.toRealPath() == directory) { "Рабочая папка была заменена." }
            restoreAll(owner, directory, value)
            paths.writeJournal(
                owner,
                value.copy(operation = "run", edits = mapOf(), changes = mapOf(), directories = listOf()),
            )
            if (snapshots.digest(directory, excluded = value.excluded.toSet()) != fingerprint) {
                error("Восстановление не подтверждено.${changedSuffix(owner, directory, value)}")
            }
        }

        private suspend fun changedSuffix(owner: Path, directory: Path, value: WorkspaceJournalEntity): String {
            val files = runCatching {
                snapshots.changedPaths(
                    directory, owner.resolve("baseline"), value.excluded.toSet(), value.omitted,
                )
            }.getOrDefault(listOf())
            return files.takeIf { it.isNotEmpty() }
                ?.joinToString(prefix = " Файлы: ", postfix = ".")
                .orEmpty()
        }

        private fun restoreTrial(owner: Path, directory: Path, value: WorkspaceJournalEntity) {
            val backup = owner.resolve("baseline")
            check(Files.isDirectory(backup, NOFOLLOW_LINKS))
            try {
                CheckoutEdits(owner, directory).restore(value)
            } finally {
                undoConfiguration(directory, value)
                value.changes.forEach { (name, change) ->
                    if (change.before != null) {
                        val original = paths.safeTarget(backup, name)
                        val restored = paths.safeTarget(directory, name)
                        check(io.read(original) == change.before && io.read(restored) == change.before)
                        io.copyAttributes(original, restored)
                    }
                }
            }
        }

        /**
         * Transactional runs own the folder while they execute: every change is treated as the
         * agent's change and reverted from the baseline. Build/cache and configured exclusions are
         * outside the baseline and are never touched.
         */
        @Suppress("LongMethod", "CyclomaticComplexMethod") // One transactional restore: delete, overwrite, prune.
        private suspend fun restoreAll(owner: Path, directory: Path, value: WorkspaceJournalEntity) {
            val backup = owner.resolve("baseline")
            check(Files.isDirectory(backup, NOFOLLOW_LINKS)) { "Исходное состояние проекта недоступно." }
            val excluded = value.excluded.toSet()
            val originalTree = snapshots.tree(backup, excluded)
            val original = originalTree.asSequence()
                .filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }
                .associateBy { io.portable(backup.relativize(it)) }
            val originalDirectories = originalTree.asSequence()
                .filter { Files.isDirectory(it, NOFOLLOW_LINKS) }
                .map { io.portable(backup.relativize(it)) }
                .toSet()
            val currentTree = snapshots.tree(directory, excluded)
            check(currentTree.none(Files::isSymbolicLink)) { "Символические ссылки не поддерживаются" }
            val current = currentTree.asSequence()
                .filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }
                .associateBy { io.portable(directory.relativize(it)) }
            val failures = mutableListOf<String>()
            originalDirectories.sortedBy { Path.of(it).nameCount }.forEach { relative ->
                if (relative.isBlank()) return@forEach
                runCatching { Files.createDirectories(directory.resolve(relative)) }
                    .rethrowCancellation().onFailure { failures += relative }
            }
            current.forEach { (relative, path) ->
                if (relative in original || relative in value.omitted) return@forEach
                if (Path.of(relative).any { sensitiveName(it.toString()) }) return@forEach
                runCatching { Files.delete(path) }.rethrowCancellation().onFailure { failures += relative }
            }
            original.forEach { (relative, source) ->
                try {
                    val target = directory.resolve(relative)
                    if (Files.exists(target, NOFOLLOW_LINKS) && Files.mismatch(source, target) == -1L) {
                        io.copyAttributes(source, target)
                    } else {
                        Files.createDirectories(target.parent)
                        io.restore(source, target)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failures += relative
                }
            }
            snapshots.tree(directory, excluded).asSequence()
                .filter { Files.isDirectory(it, NOFOLLOW_LINKS) }
                .map { io.portable(directory.relativize(it)) }
                .filter { it.isNotBlank() && it !in originalDirectories }
                .sortedByDescending { Path.of(it).nameCount }
                .forEach { relative ->
                    runCatching {
                        val path = directory.resolve(relative)
                        if (Files.isDirectory(path, NOFOLLOW_LINKS) &&
                            Files.list(path).use { it.findAny().isEmpty }
                        ) {
                            Files.delete(path)
                        }
                    }.rethrowCancellation().onFailure { failures += relative }
                }
            check(failures.isEmpty()) {
                "Не удалось восстановить файлы: ${failures.distinct().take(UnconfirmedFileLimit).joinToString()}. " +
                    "Проверьте, что они не заняты другой программой."
            }
        }

        private fun undoConfiguration(directory: Path, value: WorkspaceJournalEntity) {
            preflight(directory, value)
            value.changes.forEach { (name, change) -> restoreFile(directory, name, change) }
            removeDirectories(directory, value.directories)
        }

        private fun preflight(directory: Path, value: WorkspaceJournalEntity) {
            value.changes.forEach { (name, change) ->
                check(io.read(paths.safeTarget(directory, name)) in setOf(change.before, change.after)) {
                    "Конфликт восстановления. Изменённые файлы сохранены"
                }
                change.staging?.let { name ->
                    val staging = paths.stagingTarget(directory, name)
                    if (Files.exists(staging, NOFOLLOW_LINKS)) {
                        check(io.read(staging) == change.after) { "Незавершённая запись требует проверки" }
                    }
                }
            }
        }

        private fun restoreFile(directory: Path, name: String, change: WorkspaceJournalEntity.Change) {
            change.staging?.also { Files.deleteIfExists(paths.stagingTarget(directory, it)) }
            val path = paths.safeTarget(directory, name)
            val current = io.read(path)
            if (current != change.before) {
                check(current == change.after) { "Конфликт восстановления. Изменённые файлы сохранены" }
                if (change.before == null) {
                    check(io.read(path) == change.after) { "Конфликт восстановления. Изменённые файлы сохранены" }
                    Files.delete(path)
                } else {
                    io.replace(path, io.decode(change.before)) {
                        check(io.read(path) == change.after) { "Конфликт восстановления. Изменённые файлы сохранены" }
                    }
                }
            }
        }

        private fun removeDirectories(directory: Path, names: List<String>) {
            names.sortedByDescending { Path.of(it).nameCount }.forEach { name ->
                val path = directory.resolve(name)
                check(!Files.isSymbolicLink(path))
                if (Files.isDirectory(path, NOFOLLOW_LINKS)) Files.list(path).use { children ->
                    if (children.findAny().isEmpty) Files.delete(path)
                }
            }
        }
    }

    private inner class WorkspaceArtifacts {

        suspend fun capture(
            directory: Path,
            baseline: Path,
            reviewedFiles: Map<String, String?>,
            names: Collection<String>,
        ): ExecutionResult.Artifacts {
            check(Files.isDirectory(baseline, NOFOLLOW_LINKS))
            val capture = DiffCapture(baseline, directory)
            names.filter { it.isNotEmpty() && it !in reviewedFiles }.forEach { name ->
                currentCoroutineContext().ensureActive()
                capture.append(name)
            }
            check(settings(directory, reviewedFiles.keys) == reviewedFiles) {
                "Агент изменил проверяемые настройки во время исполнения. Повторите запуск."
            }
            return artifacts(capture, settings(baseline, reviewedFiles.keys))
        }

        /** Include unreported edits, keeping the verified configuration separate from the implementation. */
        suspend fun captureAll(
            directory: Path,
            baseline: Path,
            reviewedFiles: Map<String, String?>,
            value: WorkspaceJournalEntity,
        ): ExecutionResult.Artifacts {
            check(Files.isDirectory(baseline, NOFOLLOW_LINKS))
            val names = snapshots.changedPaths(directory, baseline, value.excluded.toSet(), value.omitted)
            return capture(directory, baseline, reviewedFiles, names)
        }

        private fun artifacts(
            capture: DiffCapture,
            before: Map<String, String?>,
        ): ExecutionResult.Artifacts {
            val content = capture.implementationDiff
            return ExecutionResult.Artifacts(
                changedFiles = capture.changedFiles.toList(),
                implementationDiff = content,
                configurationBefore = before,
                sha256 = content.takeIf { it.isNotEmpty() }?.let {
                    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray()))
                },
                missing = capture.missing(),
                omittedFiles = capture.omittedFiles,
                compactDiff = capture.compactDiff,
                compactOmitted = capture.compactOmitted,
            )
        }

        fun settings(root: Path, names: Set<String>): Map<String, String?> =
            names.mapNotNull { name ->
                if (Hypothesis.filePath(name) != name) return@mapNotNull null
                val relative = Path.of(name)
                if (!contained(root, relative)) return@mapNotNull null
                val path = root.resolve(relative)
                if (Files.notExists(path, NOFOLLOW_LINKS)) name to null else text(path)?.let { name to it }
            }.toMap()

        private fun contained(root: Path, relative: Path): Boolean {
            var path = root
            return relative.none { part ->
                path = path.resolve(part)
                Files.isSymbolicLink(path)
            }
        }

        private fun text(path: Path, view: Path? = null): String? = when {
            !Files.exists(path, NOFOLLOW_LINKS) -> ""
            !Files.isRegularFile(path, NOFOLLOW_LINKS) &&
                (view == null || !CloudFilesView.isPlaceholderFile(view, path)) -> null
            Files.size(path) > ArtifactFileLimit -> null
            else -> decodeText(io.readBytes(path, ArtifactFileLimit))
        }

        private fun decodeText(bytes: ByteArray): String? {
            val value = if (bytes.any { it == 0.toByte() }) null else try {
                Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: java.nio.charset.CharacterCodingException) {
                null
            }
            return value?.takeUnless(::containsSecrets)
        }

        private inner class DiffCapture(val baseline: Path, val directory: Path) {

            // Both views use the same checked bytes. Drop the whole-file buffer as soon as it overflows.
            private var full: StringBuilder? = StringBuilder()
            private val compact = StringBuilder()
            private val files = linkedSetOf<String>()
            private val compactFiles = mutableListOf<String>()
            private var excluded = false

            val implementationDiff: String get() = (full ?: compact).toString()
            val compactDiff: String? get() = if (full == null || files.isEmpty()) null else compact.toString()
            val changedFiles: Collection<String> get() = if (full == null) compactFiles else files
            val omittedFiles: Boolean get() = excluded || (full == null && compactFiles.size < files.size)
            val compactOmitted: Boolean get() = full != null && compactFiles.size < files.size

            fun append(name: String) {
                val relative = Path.of(name)
                check(!relative.isAbsolute && relative.none { it.toString() == ".." })
                if (unsafe(name, relative)) {
                    excluded = true
                } else {
                    appendFiles(name, baseline.resolve(relative), directory.resolve(relative))
                }
            }

            private fun unsafe(name: String, relative: Path): Boolean {
                val sensitive = relative.any { sensitiveName(it.toString()) } ||
                    containsSecrets(name)
                val contained = contained(baseline, relative) && contained(directory, relative)
                return sensitive || !contained || name.any(Char::isISOControl)
            }

            private fun appendFiles(name: String, before: Path, after: Path) {
                if (Files.isDirectory(before, NOFOLLOW_LINKS) || Files.isDirectory(after, NOFOLLOW_LINKS)) return
                val existed = Files.exists(before, NOFOLLOW_LINKS)
                val exists = Files.exists(after, NOFOLLOW_LINKS)
                val old = text(before)
                val new = text(after, directory)
                when {
                    // Binary, non-text and oversized files are build/asset artifacts, not logic changes.
                    old == null || new == null -> Unit
                    old == new && existed == exists -> Unit
                    files.size >= ConfigurationFileLimit -> excluded = true
                    files.add(name) -> {
                        val executable = (!existed && Files.isExecutable(after)) ||
                            (!exists && Files.isExecutable(before))
                        appendChange(name, old.takeIf { existed }, new.takeIf { exists }, executable)
                    }
                }
            }

            private fun appendChange(name: String, before: String?, after: String?, executable: Boolean) {
                val content = full
                if (content != null) {
                    val pair = section(name, before.orEmpty(), after.orEmpty())
                    if (content.length + pair.length <= ArtifactDiffLimit) content.append(pair) else full = null
                }
                // Never truncate a file midway. A smaller later change may still fit.
                val patch = toCompactPatch(name, before, after, executable)
                if (compact.length + patch.length <= ArtifactDiffLimit) {
                    compact.append(patch)
                    compactFiles.add(name)
                }
            }

            private fun section(name: String, old: String, new: String): String = buildString {
                appendLine("--- a/$name")
                appendLine("+++ b/$name")
                if (old.isNotEmpty()) old.lineSequence().forEach { appendLine("-$it") }
                if (new.isNotEmpty()) new.lineSequence().forEach { appendLine("+$it") }
            }

            fun missing(): List<String> = buildList {
                if (changedFiles.isEmpty() && !omittedFiles) add("Агент не изменил текстовые файлы проекта.")
                if (omittedFiles) add("Некоторые файлы исключены из отчёта.")
            }
        }
    }
}

private suspend fun WorkspaceDataSource.installationBaseline(
    root: String,
    operation: String,
    fingerprint: String,
    digest: suspend () -> String,
): String? {
    // A linked series owns only its reviewed files when applying back to the original project.
    if (operation == "apply" && fingerprint.startsWith(WorktreePrefix)) return null
    val baseline = digest()
    if (fingerprint.startsWith("view:")) {
        check(operation == "apply" && executionFingerprint(root, fingerprint) == fingerprint) {
            "Рабочая папка изменилась после исполнения."
        }
    } else check(baseline == fingerprint) { "Изменения в рабочей папке" }
    return baseline
}

private fun WorkspaceJournalEntity.isWorktreeApplication(): Boolean =
    operation == "apply" && fingerprint?.startsWith(WorktreePrefix) == true

private fun WorkspaceJournalEntity.isView(): Boolean = fingerprint?.startsWith("view:") == true

private const val ArtifactFileLimit = 1_048_576
private const val ArtifactDiffLimit = 4_194_304
private const val ConfigurationFileLimit = 512
private const val ConfigurationContentLimit = 1_048_576
private const val SecretContext = 128
private val RepeatedWhitespace = Regex("""\s{2,}""")
private const val JournalContentLimit = 70_000_000
private const val HashBufferSize = 65_536
private const val WorktreePrefix = "view:worktree:"
private const val JournalDirectory = ".heartbeat-skill-journal"

private val RepairExtensions = setOf("kt", "java", "ts", "tsx", "js", "jsx")
private val RepairExcluded = setOf("buildsrc", "build-logic", "gradle", "config", "scripts", "tools", "dist")

private fun repairable(path: String): Boolean {
    val name = path.substringAfterLast('/').lowercase()
    val stem = name.substringBeforeLast('.')
    return name.substringAfterLast('.') in RepairExtensions && !containsSecrets(path) &&
        path.split('/').none { it.lowercase() in RepairExcluded } &&
        stem !in setOf("config", "settings", "gulpfile", "gruntfile") && !stem.endsWith(".config")
}
