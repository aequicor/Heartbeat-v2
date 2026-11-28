package io.github.aequicor.heartbeat.core.process.windows

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.Throws as Throwable
import kotlin.uuid.Uuid

internal class WindowsStagedArtifacts private constructor(
    val directory: Path,
    private val artifacts: WindowsLaunchArtifacts,
    private val approved: Map<Path, WindowsArtifactFingerprint>,
    private val profile: WindowsAppContainerProfile,
    private val createdPaths: List<Path>,
) : AutoCloseable {

    @Throwable(WindowsIsolationException::class)
    fun createSuspendedProcess(
        arguments: List<String>, environment: Map<String, String>, job: WindowsJobObject,
    ): WindowsSuspendedProcess = WindowsSuspendedProcess.create(artifacts, approved, arguments, directory, environment, profile, job)

    @Throwable(WindowsIsolationException::class, IOException::class)
    override fun close() {
        try {
            artifacts.close()
        } catch (failure: WindowsIsolationException) {
            deletePaths(createdPaths, failure)
            throw failure
        }
        deletePaths(createdPaths)
    }

    companion object {

        /** The caller supplies Heartbeat's private, already-created local staging parent. */
        @Throwable(WindowsIsolationException::class, IOException::class)
        fun create(
            parent: Path,
            executable: Path,
            approved: Map<Path, WindowsArtifactFingerprint>,
            profile: WindowsAppContainerProfile,
        ): WindowsStagedArtifacts {
            require(parent.isAbsolute && parent == parent.toRealPath() && Files.isDirectory(parent))
            val sourceRoot = requireNotNull(executable.parent)
            val approvedSnapshot = approved.toMap()
            require(executable in approvedSnapshot && approvedSnapshot.keys.all { it.startsWith(sourceRoot) })
            val directory = parent.resolve("Heartbeat MCP ${Uuid.random()}")
            val createdPaths = mutableListOf<Path>()
            var staged: WindowsLaunchArtifacts? = null
            return try {
                WindowsLaunchArtifacts.open(executable, approvedSnapshot.keys - executable).use { source ->
                    source.withVerifiedExecutable(approvedSnapshot) { _, _ ->
                        WindowsPrivateArtifactDirectory.create(directory, profile)
                        createdPaths.add(directory)
                        val directories = mutableSetOf(directory)
                        val stagedFingerprint = mutableMapOf<Path, WindowsArtifactFingerprint>()
                        for ((original, fingerprint) in approvedSnapshot) {
                            val relative = sourceRoot.relativize(original)
                            var current = directory
                            for (index in 0 until relative.nameCount - 1) {
                                current = current.resolve(relative.getName(index))
                                if (directories.add(current)) {
                                    Files.createDirectory(current)
                                    createdPaths.add(current)
                                }
                            }
                            val destination = directory.resolve(relative)
                            source.copyFile(original, destination)
                            createdPaths.add(destination)
                            stagedFingerprint[destination] = fingerprint
                        }
                        val stagedExecutable = directory.resolve(executable.fileName)
                        val artifacts = WindowsLaunchArtifacts.open(stagedExecutable, stagedFingerprint.keys - stagedExecutable)
                        staged = artifacts
                        artifacts.withVerifiedExecutable(stagedFingerprint) { _, _ ->
                            WindowsStagedArtifacts(directory, artifacts, stagedFingerprint, profile, createdPaths)
                        }
                    }
                }
            } catch (failure: Exception) {
                try {
                    staged?.close()
                } catch (cleanup: WindowsIsolationException) {
                    failure.addSuppressed(cleanup)
                }
                deletePaths(createdPaths, failure)
                throw failure
            }
        }

        private fun deletePaths(paths: List<Path>, original: Exception? = null) {
            var failure = original
            for (path in paths.asReversed()) {
                try {
                    Files.deleteIfExists(path)
                } catch (cleanup: IOException) {
                    if (failure == null) failure = cleanup else failure.addSuppressed(cleanup)
                }
            }
            if (original == null && failure != null) throw failure
        }
    }
}
