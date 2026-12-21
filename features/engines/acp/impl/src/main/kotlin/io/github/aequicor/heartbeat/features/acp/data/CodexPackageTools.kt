package io.github.aequicor.heartbeat.features.acp.data

import java.io.IOException
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.concurrent.TimeUnit

internal object CodexPackageTools {

    private const val TimeoutSeconds = 4L
    // Check the publisher part of each package family before exposing its tools to the child process.
    private const val Query =
        "[Console]::OutputEncoding=[Text.Encoding]::UTF8; " +
            "Get-AppxPackage -Name 'OpenAI.Codex*' -ErrorAction Stop | Sort-Object Version -Descending | " +
            "Where-Object { \$_.PackageFamilyName -eq 'OpenAI.Codex_2p2nqsd0c76g0' -or " +
            "\$_.PackageFamilyName -like 'OpenAI.CodexPrimaryRuntime.*_3k8sg7r9htsxt' } | " +
            "Select-Object -ExpandProperty InstallLocation"

    private var cached: List<Path>? = null

    // Do not cache a timeout or an interrupted query for the rest of the application lifetime.
    @Synchronized
    fun directories(): List<Path> = cached ?: locate()?.also { cached = it }.orEmpty()

    private fun locate(): List<Path>? {
        val windows = System.getenv("SystemRoot") ?: return null
        return try {
            val shell = Path.of(windows, "System32", "WindowsPowerShell", "v1.0", "powershell.exe")
            val process = ProcessBuilder(
                shell.toString(), "-NoProfile", "-NonInteractive", "-NoLogo", "-WindowStyle", "Hidden",
                "-Command", Query,
            ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            readDirectories(process)
        } catch (_: IOException) {
            null
        } catch (_: InvalidPathException) {
            null
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        }
    }

    private fun readDirectories(process: Process): List<Path>? = try {
        process.inputStream.bufferedReader().use { output ->
            if (process.waitFor(TimeoutSeconds, TimeUnit.SECONDS) && process.exitValue() == 0) {
                output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.map { Path.of(it) }.toList()
            } else null
        }
    } finally {
        if (process.isAlive) process.destroyForcibly()
    }
}
