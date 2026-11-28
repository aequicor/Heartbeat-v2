package io.github.aequicor.heartbeat.core.process.windows

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.Throws as Throwable
import kotlin.uuid.Uuid

internal class WindowsProjectSnapshot private constructor(
    val directory: Path,
    private val created: List<Path>,
) : AutoCloseable {

    @Throwable(IOException::class)
    override fun close() = deletePaths(created)

    companion object {

        private const val maxSnapshotBytes = 64L * 1024 * 1024

        @Throwable(WindowsIsolationException::class, IOException::class)
        fun create(parent: Path, profile: WindowsAppContainerProfile, project: WindowsReadOnlyProjectFiles): WindowsProjectSnapshot {
            require(parent.isAbsolute && parent == parent.toRealPath() && Files.isDirectory(parent))
            val directory = parent.resolve("Heartbeat MCP Project ${Uuid.random()}")
            val created = mutableListOf<Path>()
            try {
                WindowsPrivateArtifactDirectory.create(directory, profile, executableFiles = false)
                created.add(directory)
                val directories = mutableSetOf(directory)
                var remaining = maxSnapshotBytes
                for (file in project.relativeFiles) {
                    var destinationParent = directory
                    for (index in 0 until file.nameCount - 1) {
                        destinationParent = destinationParent.resolve(file.getName(index))
                        if (directories.add(destinationParent)) {
                            Files.createDirectory(destinationParent)
                            created.add(destinationParent)
                        }
                    }
                    val destination = destinationParent.resolve(file.fileName)
                    remaining -= WindowsLaunchArtifacts.copyProjectFile(project.root.resolve(file), destination, remaining)
                    created.add(destination)
                }
                return WindowsProjectSnapshot(directory, created)
            } catch (failure: Exception) {
                try {
                    deletePaths(created)
                } catch (cleanup: IOException) {
                    failure.addSuppressed(cleanup)
                }
                throw failure
            }
        }

        @Throwable(IOException::class)
        private fun deletePaths(paths: List<Path>) {
            var failure: IOException? = null
            for (path in paths.asReversed()) {
                try {
                    Files.deleteIfExists(path)
                } catch (cleanup: IOException) {
                    if (failure == null) failure = cleanup else failure.addSuppressed(cleanup)
                }
            }
            failure?.let { throw it }
        }
    }
}
