package io.github.aequicor.heartbeat.features.skillbuilder.data.workspace

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot.Worktree
import java.io.IOException
import java.io.Writer
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Only the series checkout is linked. Each agent gets private Git metadata. */
internal class GitWorktrees {

    private val active = ConcurrentHashMap<Path, Worktree>()

    operator fun get(path: Path): Worktree? = active[path]

    fun open(project: Path, base: Path, saved: Worktree?, recreate: Boolean, exclusions: Set<String>): Worktree {
        val source = project.toRealPath()
        check(source == project && Files.isDirectory(source.resolve(".git"), NOFOLLOW_LINKS)) {
            "Для запуска в worktree откройте корень основного репозитория Git."
        }
        val tree = saved ?: Worktree(
            source.toString(), base.resolve("heartbeat-worktree-${UUID.randomUUID()}").toString(),
            git(source, "rev-parse", "--verify", "HEAD^{commit}"), exclusions,
        )
        val root = Path.of(tree.path)
        check(tree.project == source.toString() && root.parent == base && name.matches(root.fileName.toString()))
        check(revision.matches(tree.commit)) { "Не удалось определить исходный коммит." }
        if (Files.notExists(root, NOFOLLOW_LINKS)) {
            check(recreate) { "Папка worktree недоступна. Проверьте сохранённые изменения." }
            git(source, "worktree", "add", "--quiet", "--detach", root.toString(), tree.commit)
            val admin = adminDirectory(tree)
            Files.writeString(admin.resolve(Marker), tree.commit, CREATE_NEW)
        }
        verify(tree)
        active[root] = tree
        return tree
    }

    fun verify(tree: Worktree): Path {
        val admin = adminDirectory(tree)
        val marker = admin.resolve(Marker)
        check(Files.isRegularFile(marker, NOFOLLOW_LINKS) && Files.readString(marker) == tree.commit) {
            "Worktree заменён. Папка оставлена без изменений. ${tree.path}"
        }
        return admin
    }

    private fun adminDirectory(tree: Worktree): Path {
        val root = Path.of(tree.path)
        val admin = Path.of(tree.project).resolve(".git/worktrees").resolve(root.fileName)
        val pointer = root.resolve(".git")
        check(root.toRealPath() == root && admin.toRealPath() == admin &&
            Files.isRegularFile(pointer, NOFOLLOW_LINKS) &&
            root.resolve(Files.readString(pointer).trim().removePrefix("gitdir: ")).normalize() == admin &&
            admin.resolve(Files.readString(admin.resolve("gitdir")).trim()).normalize() == pointer
        ) { "Не удалось подтвердить принадлежность worktree. Проверьте папку ${tree.path}" }
        return admin
    }

    fun remove(tree: Worktree): Boolean {
        val root = Path.of(tree.path)
        check(active.remove(root, tree))
        val admin = verify(tree)
        val changes = git(
            root, "status", "--porcelain", "--untracked-files=normal", "--ignore-submodules=none", "--ignored",
        )
        val original = Files.readString(admin.resolve("HEAD")).trim() == tree.commit
        if (changes.isNotEmpty() || !original) return false
        git(Path.of(tree.project), "worktree", "remove", root.toString())
        return true
    }

    companion object {

        private const val Marker = "heartbeat-series"
        private const val ErrorLimit = 512
        private val name = Regex("heartbeat-worktree-[0-9a-f-]{36}")
        private val revision = Regex("[0-9a-f]{40}|[0-9a-f]{64}")

        /** A shallow clone avoids hardlinks and a shared index, refs, config or writable object store. */
        fun privateGit(source: Path, destination: Path) {
            git(
                source, "clone", "--quiet", "--no-local", "--no-checkout", "--depth=1", "--no-tags",
                "--", source.toString(), destination.toString(),
            )
            git(destination, "remote", "remove", "origin")
            git(destination, "reset", "--quiet", "--mixed", "--no-refresh", "HEAD")
        }

        fun git(root: Path, vararg args: String): String {
            val command = ProcessBuilder("git", "-c", "core.longpaths=true", "-C", root.toString(), *args)
            command.environment().apply {
                keys.removeAll { it.startsWith("GIT_") }
                put("GIT_TERMINAL_PROMPT", "0")
            }
            val child = try {
                command.redirectErrorStream(true).start()
            } catch (cause: IOException) {
                throw IllegalStateException("Не удалось запустить Git. Проверьте установку Git.", cause)
            }
            try {
                child.outputStream.close()
                val message = child.inputStream.bufferedReader().use { reader ->
                    val first = reader.readLine().orEmpty()
                    reader.transferTo(Writer.nullWriter())
                    first
                }
                check(child.waitFor() == 0) {
                    if (args.first() == "rev-parse") "Не удалось найти исходный коммит Git. ${message.take(ErrorLimit)}"
                    else "Git ${args.first()}. ${message.take(ErrorLimit)}"
                }
                return message
            } finally {
                if (child.isAlive) child.destroyForcibly()
            }
        }
    }
}
