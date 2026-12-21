package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.WString
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinDef.DWORD
import com.sun.jna.platform.win32.WinError.WAIT_TIMEOUT
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.ptr.IntByReference
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Path

/** Runs a native executable with literal argv, closed stdin and a single stdout/stderr pipe. */
public object WindowsCommand {

    private const val ShutdownMillis = 2_000
    private const val BatchCommandLimit = 8_191
    private const val PercentVariable = "HEARTBEAT_LITERAL_PERCENT"
    private val PlainBatchToken = Regex("""[-A-Za-z0-9_./:\\]+""")

    private fun String.isBatchFile(): Boolean =
        endsWith(".cmd", ignoreCase = true) || endsWith(".bat", ignoreCase = true)

    /** The child and its descendants belong to the job for the duration of [consume]. */
    @Throws(IOException::class)
    public suspend fun <T> run(
        arguments: List<String>,
        directory: Path,
        environment: Map<String, String>,
        consume: suspend (output: InputStream, exitCode: () -> Int?) -> T,
    ): T {
        require(directory.isAbsolute && arguments.isNotEmpty() && arguments.none { '\u0000' in it })
        val executable = File(arguments.first())
        require(executable.name.isNotBlank() && '"' !in executable.path)
        require('.' !in executable.name || executable.extension.equals("exe", ignoreCase = true))
        val argv = listOf(executable.path) + arguments.drop(1)
        val command = argv.joinToString(" ", postfix = "\u0000", transform = ::quote).toCharArray()
        return execute(command, directory, environment, consume)
    }

    /**
     * Batch launchers such as gradlew.bat forward %* to a native program. cmd must keep every
     * metacharacter quoted until that program parses argv. CALL would add another expansion pass.
     */
    @Throws(IOException::class)
    public suspend fun <T> runBatch(
        script: Path,
        arguments: List<String>,
        directory: Path,
        environment: Map<String, String>,
        consume: suspend (output: InputStream, exitCode: () -> Int?) -> T,
    ): T {
        require(directory.isAbsolute && script.isAbsolute && script.fileName.toString().isBatchFile())
        require(arguments.none { it.any { c -> c == '\u0000' || c == '\r' || c == '\n' } })
        val shell = try {
            WindowsProcessApi.load().systemDirectory().resolve("cmd.exe")
        } catch (failure: WindowsIsolationException) {
            throw IOException("Cannot locate the system command interpreter", failure)
        }
        val invocation = buildString {
            append(quote(script.toString()))
            for (argument in arguments) {
                append(' ')
                append(if (PlainBatchToken.matches(argument)) argument else quote(argument, '"'))
            }
        }
        // A percent sign introduced by expansion is not rescanned. No argument data goes into the environment.
        val literal = invocation.replace("%", "%$PercentVariable%")
        val command = "\"$shell\" /d /s /v:off /c \"$literal\""
        if (command.length > BatchCommandLimit) throw IOException("Batch command exceeds the cmd.exe limit")
        val variables = if ('%' in invocation) environment + (PercentVariable to "%") else environment
        return execute((command + '\u0000').toCharArray(), directory, variables, consume)
    }

    private suspend fun <T> execute(
        command: CharArray,
        directory: Path,
        environment: Map<String, String>,
        consume: suspend (InputStream, () -> Int?) -> T,
    ): T {
        val kernel = Kernel32.INSTANCE
        try {
            WindowsStdioPipes.create(kernel).use { pipes ->
                pipes.stdin.close()
                return runWithPipes(kernel, pipes, command, directory, environment, consume)
            }
        } catch (failure: WindowsIsolationException) {
            throw IOException("Windows command failed", failure)
        }
    }

    private suspend fun <T> runWithPipes(
        kernel: Kernel32,
        pipes: WindowsStdioPipes,
        command: CharArray,
        directory: Path,
        environment: Map<String, String>,
        consume: suspend (InputStream, () -> Int?) -> T,
    ): T {
        val api = WindowsProcessApi.load()
        var child: WinBase.PROCESS_INFORMATION? = null
        try {
            WindowsJobObject.createForCommand().use { job ->
                // Keep inheritable copies out of this JVM, including during concurrent launches.
                WindowsHandleSource.create(api, kernel).use { source ->
                    environmentBlock(environment).use { block ->
                        job.withHandle { child = launch(api, command, directory, block, it, source, pipes) }
                    }
                }
                pipes.closeChildEnds()
                val process = checkNotNull(child).hProcess
                return consume(pipes.stdout) { exitCode(kernel, process) }
            }
        } finally {
            // Close the job first, then wait for the process to stop even on timeout or cancellation.
            val info = child
            if (info != null) {
                WindowsOwnedHandle(kernel, info.hProcess).use { process ->
                    WindowsOwnedHandle(kernel, info.hThread).close()
                    kernel.WaitForSingleObject(process.value(), ShutdownMillis)
                }
            }
        }
    }

    private fun launch(
        api: WindowsProcessApi,
        command: CharArray,
        directory: Path,
        environment: Memory,
        job: HANDLE,
        source: WindowsHandleSource,
        pipes: WindowsStdioPipes,
    ): WinBase.PROCESS_INFORMATION {
        val input = source.duplicate(pipes.childInput.value())
        val output = source.duplicate(pipes.childOutput.value())
        val flags = WinBase.CREATE_UNICODE_ENVIRONMENT or WinBase.EXTENDED_STARTUPINFO_PRESENT or
            WinBase.CREATE_NO_WINDOW
        val info = WinBase.PROCESS_INFORMATION()
        WindowsProcessAttributes.forCommand(job, source.handle(), input, output).use { attributes ->
            val startup = WindowsStartupInfo().apply {
                startupInfo.cb = DWORD(size().toLong())
                startupInfo.dwFlags = WinBase.STARTF_USESTDHANDLES
                startupInfo.hStdInput = input
                startupInfo.hStdOutput = output
                startupInfo.hStdError = output
            }
            attributes.withPointer { list ->
                startup.attributeList = list
                // The first token is always a quoted executable path.
                val started = api.CreateProcessW(
                    null, command, null, null, true, flags, environment, WString(directory.toString()), startup, info,
                )
                if (!started) throw IOException("CreateProcessW failed: ${Native.getLastError()}")
            }
        }
        return info
    }

    private fun exitCode(kernel: Kernel32, process: HANDLE): Int? {
        when (kernel.WaitForSingleObject(process, 0)) {
            WAIT_TIMEOUT -> return null
            WinBase.WAIT_OBJECT_0 -> {
                val code = IntByReference()
                if (kernel.GetExitCodeProcess(process, code)) return code.value
            }
        }
        throw IOException("Could not determine exit status: ${Native.getLastError()}")
    }

    internal fun environmentBlock(environment: Map<String, String>): Memory {
        require(environment.keys.all { it.isNotEmpty() && '=' !in it && '\u0000' !in it })
        require(environment.values.none { '\u0000' in it })
        val sorted = environment.toSortedMap(String.CASE_INSENSITIVE_ORDER)
        require(sorted.size == environment.size)
        val content = if (sorted.isEmpty()) "\u0000\u0000" else {
            sorted.entries.joinToString(separator = "\u0000", postfix = "\u0000\u0000") { (key, value) ->
                "$key=$value"
            }
        }
        return Memory(content.length * 2L).apply {
            content.forEachIndexed { index, character -> setShort(index * 2L, character.code.toShort()) }
        }
    }

    /** Encode one native argv value, including any literal quotes and trailing backslashes. */
    public fun quote(argument: String): String = quote(argument, '\\')

    // Native argv escapes a literal quote with a backslash. Batch forwarding needs a doubled quote
    // so cmd never leaves the quoted region around data. Both double backslashes before quotes.
    private fun quote(argument: String, escape: Char): String = buildString {
        append('"')
        var backslashes = 0
        for (character in argument) {
            if (character == '\\') {
                backslashes++
            } else {
                repeat(if (character == '"') backslashes * 2 else backslashes) { append('\\') }
                if (character == '"') append(escape)
                append(character)
                backslashes = 0
            }
        }
        repeat(backslashes * 2) { append('\\') }
        append('"')
    }
}
