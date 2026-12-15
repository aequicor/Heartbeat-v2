package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource.Outcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.compilerDiagnostic
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.diagnosticExcerpt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import java.io.IOException
import java.io.InputStream
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield

private const val DefaultTimeoutMillis = 600_000L
private const val ShutdownTimeoutMillis = 2_000L
private const val PollMillis = 20L
private const val DiagnosticLimit = 16_000
private const val OutputBytes = 65_536
private const val Truncated = "Начало вывода пропущено.\n"
// Keep normal toolchain discovery and caches, without forwarding tokens, agent configuration or JVM options.
private val CheckEnvironment = setOf(
    "PATH", "HOME", "USER", "TMPDIR", "TEMP", "TMP", "LANG", "LC_ALL", "LC_CTYPE", "TZ", "XDG_CACHE_HOME",
    "SYSTEMROOT", "WINDIR", "COMSPEC", "PATHEXT", "USERPROFILE", "APPDATA", "LOCALAPPDATA", "PROGRAMFILES",
    "JAVA_HOME", "JDK_HOME", "GRADLE_USER_HOME", "ANDROID_HOME", "ANDROID_SDK_ROOT", "ANDROID_USER_HOME",
    "KOTLIN_HOME", "KONAN_DATA_DIR", "MAVEN_HOME", "M2_HOME", "SDKROOT", "DEVELOPER_DIR",
    "NODE_PATH", "NPM_CONFIG_CACHE", "NPM_CONFIG_PREFIX", "PNPM_HOME", "YARN_CACHE_FOLDER",
)
private val SecretLine = Regex(
    """(?i)\b(?:authorization|cookie|(?:\w+_)?(?:api[_-]?key|password|token|secret))\s*[:=].*""",
)

internal class CheckDataSourceImpl(
    private val ioDispatcher: CoroutineDispatcher,
    private val timeoutMillis: Long = DefaultTimeoutMillis,
) : CheckDataSource {

    override suspend fun run(directory: String, command: String): Outcome = withContext(ioDispatcher) {
        try {
            require(directory.isNotBlank())
            require(command.none { it == '\u0000' || it == '\n' || it == '\r' })
            val path = Path.of(directory).toAbsolutePath().normalize()
            val arguments = command.arguments()
            currentCoroutineContext().ensureActive()
            execute(path, arguments)
        } catch (cause: CancellationException) {
            throw cause
        } catch (_: IllegalArgumentException) {
            Outcome(null, "Проверьте команду, кавычки и путь к проекту.")
        } catch (_: IOException) {
            Outcome(null, "Не удалось выполнить проверку. Проверьте команду и доступ к файлам.")
        } catch (_: SecurityException) {
            Outcome(null, "Нет разрешения на запуск проверки.")
        }
    }

    private suspend fun execute(path: Path, arguments: List<String>): Outcome {
        val real = path.toRealPath()
        val builder = ProcessBuilder(arguments).directory(real.toFile()).redirectErrorStream(true)
        builder.environment().keys.removeIf { it.uppercase() !in CheckEnvironment }
        val process = builder.start()
        try {
            process.outputStream.close()
            val output = OutputTail(path, real)
            val exit = withTimeoutOrNull(timeoutMillis) {
                // Drain both streams without a blocking read that would prevent cancellation.
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val running = process.isAlive
                    if (output.readAvailable(process.inputStream)) yield()
                    else if (running) delay(PollMillis)
                    else break
                }
                process.exitValue()
            }
            val suffix = if (exit == null) "\nПревышено время проверки." else ""
            val text = output.diagnostic(DiagnosticLimit - suffix.length)
            return Outcome(exit, (text + suffix).trim())
        } finally {
            if (process.isAlive) withContext(NonCancellable) { process.terminateTree() }
            process.inputStream.close()
        }
    }

    private suspend fun Process.terminateTree() {
        val children = descendants().use { it.toList() }
        children.asReversed().forEach { it.destroyForcibly() }
        destroyForcibly()
        withTimeoutOrNull(ShutdownTimeoutMillis) {
            while (isAlive || children.any { it.isAlive }) delay(PollMillis)
        }
    }

    /** Retain the tail where build tools normally put their failure summary. */
    private class OutputTail(private val path: Path, private val real: Path) {

        private val buffer = ByteArray(OutputBytes)
        private var end = 0
        private var wrapped = false
        private var partial: ByteArray? = byteArrayOf()
        private var compilerError: String? = null

        fun readAvailable(input: InputStream): Boolean {
            val available = input.available()
            if (available == 0) return false
            if (end == buffer.size) {
                rememberCompilerError()
                end = 0
                wrapped = true
            }
            val read = input.read(buffer, end, minOf(available, buffer.size - end))
            if (read > 0) end += read
            return read > 0
        }

        // Inspect complete lines before they are overwritten. Join split lines as bytes so UTF-8 paths
        // can still be redacted. Discard an oversized line until its terminator, including any secret suffix.
        private fun rememberCompilerError() {
            if (compilerError != null) return
            val bytes = partial?.plus(buffer) ?: buffer
            val newline = '\n'.code.toByte()
            val start = if (partial == null) bytes.indexOf(newline) + 1 else 0
            val last = bytes.lastIndexOf(newline)
            if (last > start) compilerError = bytes.decodeToString(start, last).sanitized().compilerDiagnostic()
            partial = if (last < 0 || compilerError != null) null else bytes.copyOfRange(last + 1, bytes.size)
        }

        fun diagnostic(limit: Int): String {
            val tail = if (wrapped) {
                val bytes = buffer.copyOfRange(end, buffer.size) + buffer.copyOf(end)
                // The first partial line could contain a path or a credential without its prefix.
                bytes.toString(Charsets.UTF_8).substringAfter('\n', "")
            } else {
                buffer.decodeToString(endIndex = end)
            }
            val sanitized = tail.sanitized()
            val error = compilerError
            val text = if (error != null && error !in sanitized) "$error\n$sanitized" else sanitized
            return if (wrapped || text.length > limit) {
                Truncated + text.diagnosticExcerpt(limit - Truncated.length)
            } else text
        }

        private fun String.sanitized(): String =
            redactSecrets().replace(SecretLine, "[скрыто]").hidePath(real).hidePath(path).trim()

        private fun String.hidePath(path: Path): String =
            replace(path.toUri().toASCIIString().trimEnd('/'), ".", ignoreCase = true)
                .replace(path.toString(), ".", ignoreCase = true)
                .replace(path.toString().replace('\\', '/'), ".", ignoreCase = true)
                .replace(path.toUri().rawPath.trimEnd('/'), ".", ignoreCase = true)
    }
}

/** Split explicit arguments only. No variable expansion, globbing, redirects or implicit shell. */
private fun String.arguments(): List<String> {
    val result = mutableListOf<String>()
    var index = 0
    while (index < length) {
        if (this[index].isWhitespace()) {
            index++
            continue
        }
        val value = StringBuilder()
        var quote: Char? = null
        while (index < length) {
            val c = this[index++]
            when {
                c == quote -> quote = null
                c == '\\' && escaped(getOrNull(index), quote) -> value.append(this[index++])
                quote != null -> value.append(c)
                c == '"' || c == '\'' -> quote = c
                c.isWhitespace() -> break
                else -> value.append(c)
            }
        }
        require(quote == null)
        result.add(value.toString())
    }
    require(!result.firstOrNull().isNullOrBlank())
    return result
}

private fun escaped(next: Char?, quote: Char?): Boolean = when (quote) {
    '\'' -> false
    '"' -> next == '"'
    else -> next == '"' || next == '\'' || next?.isWhitespace() == true
}
