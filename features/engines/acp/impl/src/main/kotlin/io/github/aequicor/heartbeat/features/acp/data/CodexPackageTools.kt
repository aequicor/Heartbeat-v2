package io.github.aequicor.heartbeat.features.acp.data

import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.concurrent.TimeUnit

// Both npm and WinGet can install rg in AppData. The parent can see those files while the
// Windows sandbox cannot. Append the signed app's resources after the existing search path.
internal fun addWindowsRipgrep(environment: MutableMap<String, String>, packageDirectory: () -> Path?) {
    val path = environment["PATH"].orEmpty()
    val directory = packageDirectory() ?: return
    if (!directory.isAbsolute || !Files.isRegularFile(directory.resolve("rg.exe"))) return
    if (path.split(';').none { it.trim('"').equals(directory.toString(), ignoreCase = true) }) {
        environment["PATH"] = if (path.isBlank()) directory.toString() else "$path;$directory"
    }
}

internal object CodexPackageTools {

    private const val TimeoutSeconds = 4L
    private const val Query =
        "[Console]::OutputEncoding=[Text.Encoding]::UTF8; " +
            "Get-AppxPackage -Name OpenAI.Codex | Select-Object -First 1 -ExpandProperty InstallLocation"

    val directory: Path? by lazy { locate() }

    private fun locate(): Path? {
        val windows = System.getenv("SystemRoot") ?: return null
        return try {
            val shell = Path.of(windows, "System32", "WindowsPowerShell", "v1.0", "powershell.exe")
            val process = ProcessBuilder(
                shell.toString(), "-NoProfile", "-NonInteractive", "-NoLogo", "-WindowStyle", "Hidden",
                "-Command", Query,
            ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            readDirectory(process)
        } catch (_: IOException) {
            null
        } catch (_: InvalidPathException) {
            null
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        }
    }

    private fun readDirectory(process: Process): Path? = try {
        process.inputStream.bufferedReader().use { output ->
            if (process.waitFor(TimeoutSeconds, TimeUnit.SECONDS) && process.exitValue() == 0) {
                output.readLine()?.trim()?.takeIf { it.isNotEmpty() }?.let { Path.of(it, "app", "resources") }
            } else null
        }
    } finally {
        if (process.isAlive) process.destroyForcibly()
    }
}
