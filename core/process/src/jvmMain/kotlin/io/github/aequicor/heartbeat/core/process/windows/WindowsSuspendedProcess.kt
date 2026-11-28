package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.platform.win32.BaseTSD.SIZE_T
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase.PROCESS_INFORMATION
import com.sun.jna.platform.win32.WinBase.WAIT_FAILED
import com.sun.jna.platform.win32.WinBase.WAIT_OBJECT_0
import com.sun.jna.platform.win32.WinError.WAIT_TIMEOUT
import com.sun.jna.platform.win32.WinDef.DWORD
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.ptr.IntByReference
import java.nio.file.Path
import kotlin.Throws as Throwable

internal class WindowsSuspendedProcess private constructor(
    private val api: WindowsProcessApi,
    private val kernel: Kernel32,
    private val process: WindowsOwnedHandle,
    private val thread: WindowsOwnedHandle,
    val pipes: WindowsStdioPipes,
) : AutoCloseable {

    private var resumed = false

    fun handle(): HANDLE = process.value()

    @Throwable(WindowsIsolationException::class)
    fun awaitExit(timeoutMillis: Int): Boolean {
        val copy = process.duplicateOrNull() ?: return true
        return copy.use {
            when (val state = kernel.WaitForSingleObject(it.value(), timeoutMillis)) {
                WAIT_OBJECT_0 -> true
                WAIT_TIMEOUT -> false
                WAIT_FAILED -> throw WindowsIsolationException("Wait for child exit", Native.getLastError())
                else -> throw WindowsIsolationException("Wait for child exit", state)
            }
        }
    }

    @Synchronized
    @Throwable(WindowsIsolationException::class)
    fun resume() {
        check(!resumed)
        val previousCount = api.ResumeThread(thread.value())
        if (previousCount != 1) throw WindowsIsolationException("ResumeThread", Native.getLastError())
        resumed = true
        thread.close()
    }

    @Synchronized
    @Throwable(WindowsIsolationException::class)
    override fun close() {
        process.handleOrNull()?.let { handle ->
            if (kernel.WaitForSingleObject(handle, 0) != WAIT_OBJECT_0) {
                val terminationError = if (kernel.TerminateProcess(handle, 1)) null else Native.getLastError()
                // Closing the job can already have initiated termination while the process is still unsignalled.
                val exit = kernel.WaitForSingleObject(handle, shutdownWaitMillis)
                if (exit == WAIT_FAILED) throw WindowsIsolationException("Wait for child exit", Native.getLastError())
                if (exit != WAIT_OBJECT_0) {
                    if (terminationError != null) throw WindowsIsolationException("TerminateProcess", terminationError)
                    throw WindowsIsolationException("Wait for child exit", exit)
                }
            }
        }
        process.use { thread.use { pipes.close() } }
    }

    companion object {

        private const val createSuspended = 0x00000004
        private const val unicodeEnvironment = 0x00000400
        private const val extendedStartupInfo = 0x00080000
        private const val noWindow = 0x08000000
        private const val useStdHandles = 0x00000100
        private const val shutdownWaitMillis = 5000
        private const val systemCallDisablePolicy = 4
        private const val disallowWin32kSystemCalls = 1
        private const val processNameNative = 1

        /** The caller keeps the verified artifacts pinned for the process lifetime. */
        @Throwable(WindowsIsolationException::class)
        fun create(
            artifacts: WindowsLaunchArtifacts,
            expectedFingerprint: Map<Path, WindowsArtifactFingerprint>,
            arguments: List<String>,
            workingDirectory: Path,
            environment: Map<String, String>,
            profile: WindowsAppContainerProfile,
            job: WindowsJobObject,
        ): WindowsSuspendedProcess = artifacts.withVerifiedExecutable(expectedFingerprint) { executable, nativePath ->
            require(workingDirectory.isAbsolute)
            require(arguments.none { '\u0000' in it })
            val api = WindowsProcessApi.load()
            val kernel = Kernel32.INSTANCE
            val command = (listOf(executable) + arguments).joinToString(" ", transform = ::quote) + '\u0000'
            environmentBlock(environment).use { block ->
                val pipes = WindowsStdioPipes.create(kernel)
                var child: WindowsSuspendedProcess? = null
                try {
                    profile.withSid { sid ->
                        job.withHandle { jobHandle ->
                            WindowsHandleSource.create(api, kernel).use { source ->
                                createChild(api, kernel, executable, command, workingDirectory, block, sid, jobHandle, source, pipes)
                                    .also { child = it }
                            }.also {
                                pipes.closeChildEnds()
                                it.verify(jobHandle, sid, nativePath)
                            }
                        }
                    }
                } catch (failure: Exception) {
                    child?.closeAfter(failure)
                    pipes.closeAfter(failure)
                    throw failure
                }
            }
        }

        private fun createChild(
            api: WindowsProcessApi,
            kernel: Kernel32,
            executable: String,
            command: String,
            workingDirectory: Path,
            environment: Memory,
            sid: Pointer,
            job: HANDLE,
            source: WindowsHandleSource,
            pipes: WindowsStdioPipes,
        ): WindowsSuspendedProcess {
            val stdin = source.duplicate(pipes.childInput.value())
            val stdout = source.duplicate(pipes.childOutput.value())
            val stderr = source.duplicate(pipes.childError.value())
            return WindowsProcessAttributes.create(sid, job, source.handle(), stdin, stdout, stderr).use { attributes ->
                val startup = WindowsStartupInfo().apply {
                    startupInfo.cb = DWORD(size().toLong())
                    startupInfo.dwFlags = useStdHandles
                    startupInfo.hStdInput = stdin
                    startupInfo.hStdOutput = stdout
                    startupInfo.hStdError = stderr
                }
                val info = PROCESS_INFORMATION()
                attributes.withPointer { list ->
                    startup.attributeList = list
                    val created = api.CreateProcessW(
                        WString(executable), command.toCharArray(), null, null, true,
                        createSuspended or unicodeEnvironment or extendedStartupInfo or noWindow,
                        environment, WString(workingDirectory.toString()), startup, info,
                    )
                    if (!created) throw WindowsIsolationException("CreateProcessW", Native.getLastError())
                }
                WindowsSuspendedProcess(
                    api, kernel, WindowsOwnedHandle(kernel, info.hProcess), WindowsOwnedHandle(kernel, info.hThread), pipes,
                )
            }
        }

        private fun environmentBlock(environment: Map<String, String>): Memory {
            require(environment.keys.all { it.isNotEmpty() && '=' !in it && '\u0000' !in it })
            require(environment.values.none { '\u0000' in it })
            val sorted = environment.toSortedMap(String.CASE_INSENSITIVE_ORDER)
            require(sorted.size == environment.size)
            val content = if (sorted.isEmpty()) "\u0000\u0000" else {
                sorted.entries.joinToString(separator = "\u0000", postfix = "\u0000\u0000") { (key, value) -> "$key=$value" }
            }
            return Memory(content.length * 2L).apply {
                content.forEachIndexed { index, character -> setShort(index * 2L, character.code.toShort()) }
            }
        }

        private fun quote(argument: String): String = buildString {
            append('"')
            var backslashes = 0
            for (character in argument) {
                if (character == '\\') {
                    backslashes++
                } else {
                    repeat(if (character == '"') backslashes * 2 + 1 else backslashes) { append('\\') }
                    append(character)
                    backslashes = 0
                }
            }
            repeat(backslashes * 2) { append('\\') }
            append('"')
        }

        private fun AutoCloseable.closeAfter(failure: Exception) {
            try {
                close()
            } catch (cleanup: Exception) {
                failure.addSuppressed(cleanup)
            }
        }
    }

    private fun verify(job: HANDLE, sid: Pointer, expectedImage: String) {
        val inJob = IntByReference()
        val process = handle()
        if (!api.IsProcessInJob(process, job, inJob)) throw WindowsIsolationException("IsProcessInJob", Native.getLastError())
        if (inJob.value == 0) throw WindowsIsolationException("Verify child job", 0)
        WindowsChildToken.verify(process, sid)
        val imagePath = CharArray(32_768)
        val length = IntByReference(imagePath.size)
        if (!api.QueryFullProcessImageNameW(process, processNameNative, imagePath, length)) {
            throw WindowsIsolationException("QueryFullProcessImageNameW", Native.getLastError())
        }
        if (imagePath.concatToString(0, length.value) != expectedImage) {
            throw WindowsIsolationException("Verify child executable path", 0)
        }
        if (mitigationFlags(process, systemCallDisablePolicy) and disallowWin32kSystemCalls == 0) {
            throw WindowsIsolationException("Verify child Win32k restriction", 0)
        }
        WindowsAppContainerNetworkPolicy.verify(sid, api)
    }

    private fun mitigationFlags(process: HANDLE, policy: Int): Int =
        Memory(Int.SIZE_BYTES.toLong()).use { flags ->
            if (!api.GetProcessMitigationPolicy(process, policy, flags, SIZE_T(flags.size()))) {
                throw WindowsIsolationException("GetProcessMitigationPolicy", Native.getLastError())
            }
            flags.getInt(0)
        }
}
