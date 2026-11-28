package io.github.aequicor.heartbeat.core.process.windows

import java.io.IOException
import java.nio.file.Path
import java.util.Collections
import kotlin.Throws as Throwable

/** Prepared image and effective settings for one immutable consent decision. */
internal class WindowsLocalLaunchPlan private constructor(
    val executable: Path,
    val stagingParent: Path,
    val arguments: List<String>,
    val artifacts: Map<Path, WindowsArtifactFingerprint>,
    private val environment: Map<String, String>,
    val readOnlyProject: WindowsReadOnlyProjectFiles?,
) {

    private val approval = Approval()

    val environmentNames: Set<String> = Collections.unmodifiableSet(
        if (readOnlyProject == null) environment.keys else environment.keys + projectDirectoryVariable,
    )

    val jobLimits: WindowsJobObject.Limits = WindowsJobObject.sandboxLimits

    /** Called by the trusted consent flow after it presents this plan. */
    fun approve(): Approval = approval

    @Throwable(WindowsIsolationException::class, IOException::class)
    fun start(approval: Approval): WindowsLocalProcess {
        if (approval !== this.approval) throw WindowsIsolationException("Verify local MCP approval", 0)
        val profile = WindowsAppContainerProfile.create()
        var job: WindowsJobObject? = null
        var stage: WindowsStagedArtifacts? = null
        var project: WindowsProjectSnapshot? = null
        try {
            val createdJob = WindowsJobObject.create()
            job = createdJob
            if (createdJob.limits() != jobLimits) throw WindowsIsolationException("Verify approved job limits", 0)
            val createdStage = WindowsStagedArtifacts.create(stagingParent, executable, artifacts, profile)
            stage = createdStage
            val prepared = readOnlyProject?.let { WindowsProjectSnapshot.create(stagingParent, profile, it) }
            project = prepared
            val childEnvironment = if (prepared == null) environment else
                environment + (projectDirectoryVariable to prepared.directory.toString())
            val child = createdStage.createSuspendedProcess(arguments, childEnvironment, createdJob)
            return WindowsLocalProcess(child, createdStage, createdJob, profile, prepared)
        } catch (failure: Exception) {
            for (resource in listOfNotNull(job, stage, project, profile)) {
                try {
                    resource.close()
                } catch (cleanup: Exception) {
                    failure.addSuppressed(cleanup)
                }
            }
            throw failure
        }
    }

    internal class Approval

    companion object {

        private val runtimeEnvironmentNames = listOf("SystemRoot", "LOCALAPPDATA")
        internal const val projectDirectoryVariable = "HEARTBEAT_MCP_PROJECT_DIR"

        @Throwable(WindowsIsolationException::class, IOException::class)
        fun inspect(
            executable: Path,
            dependencies: Set<Path>,
            stagingParent: Path,
            arguments: List<String>,
            environment: Map<String, String>,
            readOnlyProject: WindowsReadOnlyProjectFiles? = null,
        ): WindowsLocalLaunchPlan {
            val commandArguments = Collections.unmodifiableList(arguments.toList())
            require(commandArguments.none { '\u0000' in it })
            val childEnvironment = LinkedHashMap(environment)
            require(childEnvironment.keys.all { key ->
                key.isNotEmpty() && '=' !in key && '\u0000' !in key &&
                    !key.equals(projectDirectoryVariable, ignoreCase = true) &&
                    runtimeEnvironmentNames.none { it.equals(key, ignoreCase = true) }
            })
            require(childEnvironment.values.none { '\u0000' in it })
            require(childEnvironment.toSortedMap(String.CASE_INSENSITIVE_ORDER).size == childEnvironment.size)
            for (name in runtimeEnvironmentNames) {
                childEnvironment[name] = System.getenv(name)?.takeIf(String::isNotBlank)
                    ?: throw WindowsIsolationException("Resolve Windows runtime environment", 0)
            }
            val parent = stagingParent.toRealPath()
            require(stagingParent == parent)
            val fingerprint = WindowsLaunchArtifacts.open(executable, dependencies.toSet()).use { it.fingerprint }
            return WindowsLocalLaunchPlan(executable, parent, commandArguments, fingerprint, childEnvironment, readOnlyProject)
        }
    }
}
