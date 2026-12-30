package io.github.aequicor.heartbeat.features.skillbuilder.data.view

import com.sun.jna.Platform
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/** Paths are relative to directory. A materialized fallback has no change index. */
internal interface ExecutionView : AutoCloseable {

    val directory: Path

    /** Indexed views can prune excluded directories before opening them. Paths are relative to the view. */
    fun changes(includeDirectory: (Path) -> Boolean = { true }): Set<Path>?

    override fun close()

    companion object {

        /** [excluded] are the project's snapshot exclusions; an indexed view leaves them unpublished. */
        fun open(
            source: Path,
            owner: Path,
            excluded: Set<String> = setOf(),
            linked: Boolean = false,
        ): ExecutionView? {
            check(!owner.startsWith(source) && !source.startsWith(owner))
            // A linked worktree's .git file redirects writes to a repository outside the projection.
            val git = source.resolve(".git")
            check(linked || Files.notExists(git, NOFOLLOW_LINKS) || Files.isDirectory(git, NOFOLLOW_LINKS)) {
                "Для изолированного исполнения откройте основной репозиторий Git."
            }
            return if (Platform.isWindows()) {
                CloudFilesView.open(source, owner, excluded, linked)
            } else {
                UnionView.open(source, owner, linked)
            }
        }
    }
}
