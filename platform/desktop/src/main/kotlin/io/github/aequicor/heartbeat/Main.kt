@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package io.github.aequicor.heartbeat

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import dev.zacsweers.metro.createGraphFactory
import io.github.aequicor.heartbeat.core.process.SubprocessGuard
import io.github.aequicor.heartbeat.designsystem.components.HbAppName
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.resources.Res
import io.github.aequicor.heartbeat.di.DesktopGraph
import io.github.aequicor.heartbeat.navigation.decompose.PendingFeatureChanges
import java.awt.EventQueue
import java.awt.Window
import java.io.File
import javax.swing.ImageIcon
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.aequicor.uikit.workspace.WorkspaceSize

fun main() {
    println("Heartbeat started")

    configurePackagedJna()

    // Install before the first subprocess starts: job membership is fixed when a process is created.
    val guardFailure = SubprocessGuard.installKillOnExit()
    if (guardFailure != null) {
        System.err.println("Heartbeat: subprocess kill-on-exit job unavailable: $guardFailure")
    }
    Runtime.getRuntime().addShutdownHook(Thread({ SubprocessGuard.forceStopRemaining() }, "subprocess-shutdown"))

    val dataDirectory = desktopDataDirectory()
    ensureDataDirectory(dataDirectory)

    val graph = createGraphFactory<DesktopGraph.Factory>().create(dataDirectory)
    initializeStorage(graph)
    graph.appCoroutineScope.launch {
        if (!graph.mcpStorageStartup.recover()) {
            System.err.println("MCP secret recovery deferred")
        }
    }

    val lifecycle = LifecycleRegistry()
    lifecycle.resume()

    application {
        val isDark = isSystemInDarkTheme()
        val appearance = if (isDark) HbAppearance.Dark else HbAppearance.Light

        val shell = remember(graph) {
            graph.shellComponentFactory.create(
                componentContext = DefaultComponentContext(lifecycle),
                dispatcher = Dispatchers.Main,
            )
        }

        val shutdownScope = rememberCoroutineScope()
        val onClose: () -> Unit = remember(graph, shutdownScope) {
            var closing = false
            {
                if (!closing) {
                    closing = true
                    shutdownScope.launch {
                        val stack = shell.childStack.value
                        val roots = (stack.backStack + stack.active).map { it.instance }
                        for (root in roots.filterIsInstance<PendingFeatureChanges>()) {
                            if (!root.prepareToLeave()) {
                                closing = false
                                return@launch
                            }
                        }
                        try {
                            lifecycle.destroy()
                            graph.aiEngineFacade.dispose()
                        } finally {
                            // Cancelled chat turns still commit their last received state.
                            graph.appCoroutineScope.coroutineContext.job.cancelAndJoin()
                            graph.databaseInitializer.close()
                            exitApplication()
                        }
                    }
                }
            }
        }
        val state = rememberWindowState(width = WorkspaceSize.WindowWidth, height = WorkspaceSize.WindowHeight)
        val os = System.getProperty("os.name")
        val codeFont = remember(os) { if (os.startsWith("Windows")) FontFamily("Consolas") else FontFamily.Monospace }
        val shellModifier = remember { startupProbeModifier(::exitApplication) }.fillMaxSize()
        val content: @Composable () -> Unit = {
            DesktopWorkspace(graph, shell, appearance, codeFont, shellModifier)
        }
        when {
            os.startsWith("Windows") || os.startsWith("Mac") -> EdgeToEdgeHeartbeatWindow(state, onClose, content)
            else -> SystemHeartbeatWindow(state, onClose, content)
        }
    }
}

// Packaging uses a disposable profile. Its first draw can precede workspace loading,
// so waiting for the interactive draft flush here can block the probe indefinitely.
private fun startupProbeModifier(exitProbe: () -> Unit): Modifier {
    val marker = System.getenv("HEARTBEAT_STARTUP_PROBE") ?: return Modifier
    var reported = false
    return Modifier.drawWithContent {
        drawContent()
        if (!reported) {
            reported = true
            File(marker).writeText(System.currentTimeMillis().toString())
            EventQueue.invokeLater(exitProbe)
        }
    }
}

private fun configurePackagedJna() {
    val resources = System.getProperty("compose.application.resources.dir") ?: return
    val nativeDirectory = File(resources, "jna")
    if (File(nativeDirectory, "jnidispatch.dll").isFile && System.getProperty("jna.boot.library.path") == null) {
        // Windows sandbox permission checks can fail even when temp file creation works.
        System.setProperty("jna.boot.library.path", nativeDirectory.absolutePath)
    }
}

/** Linux uses the compositor's standard window controls and the same Aurora content. */
@Composable
private fun SystemHeartbeatWindow(
    state: WindowState,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    androidx.compose.ui.window.Window(onCloseRequest = onClose, state = state, title = HbAppName) {
        DesktopWindowIcons(window)
        content()
    }
}

@Composable
internal fun DesktopWindowIcons(window: Window) {
    LaunchedEffect(window) {
        window.iconImages = withContext(Dispatchers.IO) {
            listOf(
                "drawable/heartbeat_lab_mark.png",
                "files/heartbeat-lab-20.png",
                "drawable-hdpi/heartbeat_lab_mark.png",
                "drawable-xhdpi/heartbeat_lab_mark.png",
                "files/heartbeat-lab-40.png",
                "drawable-xxhdpi/heartbeat_lab_mark.png",
                "drawable-xxxhdpi/heartbeat_lab_mark.png",
            ).map { path -> ImageIcon(Res.readBytes(path)).image }
        }
    }
}

/**
 * Application data directory: `%LOCALAPPDATA%\Heartbeat` on Windows and `~/.heartbeat` elsewhere.
 * The entry point owns the path; the database and preferences modules receive it as a string.
 *
 * `HEARTBEAT_DATA_DIR` overrides the location. The Gradle dev-run task uses it to keep the
 * sandboxed desktop process inside the writable build directory; a normal installation does not
 * set it.
 */
private fun desktopDataDirectory(): String {
    val override = System.getenv("HEARTBEAT_DATA_DIR")
    if (!override.isNullOrBlank()) {
        return File(override).absolutePath
    }

    val localAppData = System.getenv("LOCALAPPDATA")
    return if (!localAppData.isNullOrBlank()) {
        File(localAppData, "Heartbeat").absolutePath
    } else {
        File(System.getProperty("user.home"), ".heartbeat").absolutePath
    }
}

/**
 * Ensures the data directory exists before the database is opened. Without this check a read-only
 * location surfaces as an opaque `SQLITE_CANTOPEN`; report the real cause instead.
 */
private fun ensureDataDirectory(directory: String) {
    val dataDirectory = File(directory)
    if (!dataDirectory.isDirectory && !dataDirectory.mkdirs()) {
        System.err.println(
            "Heartbeat storage initialization failed: cannot create data directory $directory",
        )
        exitProcess(1)
    }
}

/**
 * Opens the database before any shell binding can request a repository. A failure is reported and
 * terminates the process: the entry point must not start features on a database whose migration
 * failed, and it must not delete user data to recover.
 */
@Suppress("TooGenericExceptionCaught") // Any driver or migration failure must stop startup.
private fun initializeStorage(graph: DesktopGraph) {
    try {
        graph.databaseInitializer.initialize()
    } catch (error: Exception) {
        System.err.println("Heartbeat storage initialization failed: ${error.message}")
        graph.databaseInitializer.close()
        graph.appCoroutineScope.cancel()
        exitProcess(1)
    }
}
