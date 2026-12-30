package io.github.aequicor.heartbeat.features.skillbuilder.data.view

import com.sun.jna.Platform
import io.github.aequicor.heartbeat.features.skillbuilder.data.workspace.GitWorktrees
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists

/** unionfs-fuse, with exactly one writable branch and one read-only branch. */
internal class UnionView private constructor(
    private val owner: Path,
    private val child: Process,
) : ExecutionView {

    override val directory: Path = owner.resolve("mount")

    override fun changes(includeDirectory: (Path) -> Boolean): Set<Path> {
        check(child.isAlive) { "Виртуальная папка отключена." }
        return changedPaths(owner.resolve("upper"))
    }

    override fun close() {
        detach(owner)
        if (!child.waitFor(StopSeconds, TimeUnit.SECONDS)) child.destroy()
    }

    companion object {

        private const val Hidden = "_HIDDEN~"
        private const val StopSeconds = 3L
        private const val UnmountSeconds = 10L
        private const val ReadyAttempts = 200
        private const val RetryMillis = 25L
        private val prefixes = listOf("/opt/homebrew/bin", "/usr/local/bin", "/usr/bin", "/bin", "/sbin")

        private fun executable(vararg names: String): String? = prefixes.asSequence()
            .flatMap { dir -> names.map { Path.of(dir, it) } }
            .firstOrNull { Files.isRegularFile(it) && Files.isExecutable(it) }?.toString()

        private fun unmount(): String? = if (Platform.isMac()) executable("umount")
            else executable("fusermount3", "fusermount")

        private fun canMount(source: Path, owner: Path): Boolean {
            if (unmount() == null || !Platform.isMac() && !Files.exists(Path.of("/dev/fuse"))) return false
            return listOf(source, owner).none { it.toString().any { ch -> ch in ":=,\\" || ch.isISOControl() } }
        }

        fun open(source: Path, owner: Path, linked: Boolean = false): UnionView? {
            val binary = executable("unionfs", "unionfs-fuse")
            if (binary == null || !canMount(source, owner)) return null
            return mount(binary, source, owner, linked)
        }

        private fun mount(binary: String, source: Path, owner: Path, linked: Boolean): UnionView? {
            val upper = Files.createDirectory(owner.resolve("upper"))
            if (linked) GitWorktrees.privateGit(source, upper)
            val mount = Files.createDirectory(owner.resolve("mount"))
            val probe = ".heartbeat-" + UUID.randomUUID()
            Files.createFile(upper.resolve(probe))
            val process = ProcessBuilder(
                binary, "-f", "-o", "cow,hide_meta_files", "$upper=RW:$source=RO", mount.toString(),
            ).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            val view = UnionView(owner, process)
            var ready = false
            try {
                repeat(ReadyAttempts) {
                    if (!process.isAlive) return null
                    if (mount.resolve(probe).exists(NOFOLLOW_LINKS)) {
                        Files.delete(mount.resolve(probe))
                        check(!Files.exists(upper.resolve(probe), NOFOLLOW_LINKS))
                        ready = true
                        return view
                    }
                    Thread.sleep(RetryMillis)
                }
                error("Не удалось подключить виртуальную папку unionfs.")
            } finally {
                if (!ready) {
                    process.destroy()
                    if (!process.waitFor(StopSeconds, TimeUnit.SECONDS)) process.destroyForcibly().waitFor()
                    detach(owner)
                }
            }
        }

        /** Never let recursive cleanup enter a mounted tree, including after an application crash. */
        fun detach(owner: Path) {
            val mount = owner.resolve("mount")
            if (Files.notExists(mount, NOFOLLOW_LINKS)) return
            check(Files.isDirectory(mount, NOFOLLOW_LINKS))
            if (Files.getFileStore(mount) != Files.getFileStore(owner)) {
                val command = mutableListOf(checkNotNull(unmount()))
                if (!Platform.isMac()) command.add("-u")
                command.add(mount.toString())
                val process = ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
                if (!process.waitFor(UnmountSeconds, TimeUnit.SECONDS)) process.destroyForcibly()
            }
            // rmdir fails on a busy mount. Leave the guard in place in that case.
            Files.delete(mount)
        }

        /** Whiteouts live in .unionfs/<path>_HIDDEN~. Both file and directory whiteouts exist. */
        internal fun changedPaths(upper: Path): Set<Path> = buildSet {
            Files.walk(upper).use { stream ->
                stream.filter { it != upper }.forEach { entry ->
                    val path = upper.relativize(entry)
                    if (path.getName(0).toString() == ".unionfs") {
                        if (path.nameCount > 1 && path.fileName.toString().endsWith(Hidden)) {
                            val name = path.fileName.toString().removeSuffix(Hidden)
                            check(name.isNotEmpty() && name != "." && name != "..")
                            add(path.subpath(1, path.nameCount).resolveSibling(name))
                        }
                    } else if (!Files.isDirectory(entry, NOFOLLOW_LINKS)) {
                        add(path)
                    }
                }
            }
        }
    }
}
