package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class CheckDataSourceImplTest {

    private val testThreads = SkillTestDispatchers()

    private val check = CheckDataSourceImpl(testThreads.io)
    private val runtime = Path.of(System.getProperty("java.home"), "bin", "java")
    private val libraries = listOf(Worker::class.java, Unit::class.java).joinToString(File.pathSeparator) {
        Path.of(it.protectionDomain.codeSource.location.toURI()).toString()
    }
    private val program = "\"$runtime\" -cp \"$libraries\" \"${Worker::class.java.name}\""

    @Test
    fun argumentsRemainLiteralAndProcessUsesTheRequestedDirectory() = exercise { directory ->
        Files.writeString(directory.resolve("marker.txt"), "correct directory")
        val line = """$program echo 'two words' "" "quoted \"word\"" spaced\ value C:\tools\app "*" ";" """
        val answer = check.run(directory.toString(), line)
        assertEquals(0, answer.exitCode, answer.diagnostic)
        assertTrue("correct directory" in answer.diagnostic)
        assertTrue("""two words||quoted "word"|spaced value|C:\tools\app|*|;""" in answer.diagnostic)
        assertTrue("stderr line" in answer.diagnostic)
        assertTrue("tool paths only" in answer.diagnostic)
        assertFalse(directory.toString() in answer.diagnostic)
        assertFalse(directory.fileName.toString() in answer.diagnostic)
        assertFalse(directory.fileName.toString().replace(" ", "%20") in answer.diagnostic)
    }

    @Test
    fun wildcardsAndBackslashesNextToQuotesSurviveTheProcessBoundary() = exercise { directory ->
        Files.writeString(directory.resolve("marker.txt"), "correct directory")
        val values = listOf("*.txt", "mark?r.txt", "path\\\"part", "quoted \"text\"\\", "*\\")
        val command = "$program echo " + values.joinToString(" ") { "'$it'" }
        val answer = check.run(directory.toString(), command)
        assertEquals(0, answer.exitCode, answer.diagnostic)
        assertTrue(values.joinToString("|") in answer.diagnostic, answer.diagnostic)
    }

    @Test
    fun strictLaunchPreservesLiteralOuterQuotesAndArgumentBoundaries() = withStrictLaunch {
        assertEcho(it, listOf("first", "\"abc\"", "\"two words\"", "\"\"", "", "\"C:\\temp\\\"", "last"))
    }

    @Test
    fun strictLaunchPreservesNestedQuotesAlongsideWildcards() = withStrictLaunch {
        assertEcho(it, listOf("\"say \"hi\"\"", "*.txt", "mark?r.txt", "a b", "\"a\\\"b\"", "end"))
    }

    @Test
    fun strictLaunchHandlesLargeOutputAndNonzeroExit() = withStrictLaunch { directory ->
        val answer = check.run(directory.toString(), """$program fail '"quoted"'""")
        assertNotNull(answer.exitCode)
        assertNotEquals(0, answer.exitCode)
        assertTrue(answer.diagnostic.length <= 16_000)
        assertTrue("final diagnostic" in answer.diagnostic)
        assertFalse("placeholder-value" in answer.diagnostic || "sample-auth-code" in answer.diagnostic)
    }

    private fun withStrictLaunch(block: suspend CoroutineScope.(Path) -> Unit) = exercise { directory ->
        val property = "jdk.lang.Process.allowAmbiguousCommands"
        val previous = System.setProperty(property, "false")
        try {
            block(directory)
        } finally {
            if (previous == null) System.clearProperty(property) else System.setProperty(property, previous)
        }
    }

    private suspend fun assertEcho(directory: Path, values: List<String>) {
        Files.writeString(directory.resolve("marker.txt"), "correct directory")
        val command = "$program echo " + values.joinToString(" ") { "'$it'" }
        val answer = check.run(directory.toString(), command)
        assertEquals(0, answer.exitCode, answer.diagnostic)
        val lines = answer.diagnostic.lines()
        assertTrue(values.joinToString("|") in lines, answer.diagnostic)
        assertTrue("correct directory" in lines && "stderr line" in lines && "tool paths only" in lines)
    }

    @Test
    fun batAndCmdPreserveLiteralArguments() = exercise { directory ->
        if (File.separatorChar == '\\') assertBatchArguments(directory)
    }

    @Test
    fun strictBatAndCmdPreserveLiteralArguments() = withStrictLaunch { directory ->
        if (File.separatorChar == '\\') assertBatchArguments(directory)
    }

    private suspend fun assertBatchArguments(directory: Path) {
        Files.writeString(directory.resolve("marker.txt"), "correct directory")
        val values = listOf("first", "\"abc\"", "\"two words\"", "\"\"", "", "a \"b\" c", "x\\\"y", "z \\", "end")
        for (name in listOf("check wrapper.bat", "check wrapper.CmD")) {
            val file = directory.resolve(name)
            Files.writeString(file, "@echo off\r\n$program echo %*\r\n")
            val script = if (name.endsWith(".bat")) "./$name" else file.toString()
            val command = "\"$script\" " + values.joinToString(" ") { "'$it'" }
            val answer = check.run(directory.toString(), command)
            assertEquals(0, answer.exitCode, "$name: ${answer.diagnostic}")
            val lines = answer.diagnostic.lines()
            assertTrue(values.joinToString("|") in lines, "$name: ${answer.diagnostic}")
            assertTrue("correct directory" in lines && "stderr line" in lines && "tool paths only" in lines)
        }
    }

    @Test
    fun numberedBatchParametersKeepTheirPositionsAcrossQuotedSpaces() = withStrictLaunch { directory ->
        if (File.separatorChar != '\\') return@withStrictLaunch
        Files.writeString(directory.resolve("marker.txt"), "correct directory")
        val values = listOf("\"two words\"", "", "say \"yes\"", "\"\"", "last")
        for (extension in listOf("bat", "cmd")) {
            val script = directory.resolve("positions.$extension")
            val parameters = values.indices.joinToString(" ") { "\"%~${it + 1}\"" }
            Files.writeString(script, "@echo off\r\n$program echo $parameters\r\n")
            val command = "\"$script\" " + values.joinToString(" ") { "'$it'" }
            val result = check.run(directory.toString(), command)
            assertEquals(0, result.exitCode, result.diagnostic)
            assertTrue(values.joinToString("|") in result.diagnostic.lines(), result.diagnostic)
        }
    }

    @Test
    fun batchMetacharactersStayLiteralAndExitCodeIsPreserved() = withStrictLaunch { directory ->
        if (File.separatorChar != '\\') return@withStrictLaunch
        Files.writeString(directory.resolve("marker.txt"), "correct directory")
        val values = listOf(
            "--tests", "*.txt", "mark?r.txt", "%CD%", "!PATH!", "a^b", "one,two=three;four",
            "text\" & echo unexpected", "a\" > extra.txt", "a|b", "(end)", "last",
        )
        for (extension in listOf("bat", "cmd")) {
            val file = directory.resolve("script %CD% & test.$extension")
            Files.writeString(file, "@echo off\r\n$program echo %*\r\nexit /b 27\r\n")
            val command = "\"$file\" " + values.joinToString(" ") { "'$it'" }
            val result = check.run(directory.toString(), command)
            assertEquals(27, result.exitCode, result.diagnostic)
            assertTrue(values.joinToString("|") in result.diagnostic.lines(), result.diagnostic)
            assertFalse(Files.exists(directory.resolve("extra.txt")))
        }
    }

    @Test
    fun batchLaunchRejectsOverlongCommandsBeforeRunningTheScript() = exercise { directory ->
        if (File.separatorChar != '\\') return@exercise
        Files.writeString(directory.resolve("test.cmd"), "@echo marker>started.txt\r\n")
        val result = check.run(directory.toString(), "./test.cmd " + "x".repeat(8_200))
        assertNull(result.exitCode)
        assertFalse(Files.exists(directory.resolve("started.txt")))
    }

    @Test
    fun onlyKnownPackageManagersUseImplicitBatchLookup() = exercise { directory ->
        if (File.separatorChar != '\\') return@exercise
        val bin = Files.createDirectory(directory.resolve("tool dir"))
        val other = Files.createDirectory(directory.resolve("native"))
        val env = mapOf("Path" to "\"$bin\";$other", "PathExt" to ".EXE;.BAT;.CMD")
        val wrapper = Files.createFile(bin.resolve("npm.cmd"))
        Files.createFile(directory.resolve("npm.bat"))
        Files.createFile(bin.resolve("java.cmd"))

        assertNull(batchScript("java", directory, env))
        assertEquals(wrapper, batchScript("npm.cmd", directory, env))
        assertEquals(wrapper, batchScript("npm", directory, env))
        val preferred = Files.createFile(bin.resolve("npm.bat"))
        assertEquals(preferred, batchScript("npm", directory, env))
        Files.createFile(other.resolve("npm.exe"))
        assertNull(batchScript("npm", directory, env))
    }

    @Test
    fun invalidInputAndMissingExecutablesReturnNoExitCode() = exercise { directory ->
        for (command in listOf("", "''", "$program echo 'unterminated", "$program\nrun", "./missing-program")) {
            val answer = check.run(directory.toString(), command)
            assertNull(answer.exitCode)
            assertTrue(answer.diagnostic.isNotBlank())
            assertFalse(directory.toString() in answer.diagnostic)
        }
    }

    @Test
    fun drainsLargeOutputAndRedactsSecretsWithoutDiscardingTheFinalDiagnostic() = exercise { directory ->
        val answer = check.run(directory.toString(), "$program fail")
        assertNotEquals(0, answer.exitCode)
        assertTrue(answer.exitCode != null)
        assertTrue(answer.diagnostic.length <= 16_000)
        assertTrue("final diagnostic" in answer.diagnostic, answer.diagnostic.takeLast(500))
        assertFalse("placeholder-value" in answer.diagnostic)
        assertFalse("sample-auth-code" in answer.diagnostic)
    }

    @Test
    fun compilerDiagnosticSurvivesAFullOutputBufferAndALongBuildSummary() = exercise { directory ->
        val answer = check.run(directory.toString(), "$program compile")
        assertNotEquals(0, answer.exitCode)
        assertTrue(answer.diagnostic.length <= 16_000)
        assertTrue("Index.java:17: error: cannot find symbol" in answer.diagnostic)
        assertTrue("final diagnostic" in answer.diagnostic)
        assertFalse(directory.toString() in answer.diagnostic)
        assertFalse("sample-auth-code" in answer.diagnostic)
    }

    @Test
    fun timeoutStopsTheCommandAndReportsItsCause() = exercise { directory ->
        assertTimeout(directory, "$program sleep")
    }

    @Test
    fun strictLaunchTimesOutOnSilentProcesses() = withStrictLaunch { directory ->
        assertTimeout(directory, """$program sleep '"quoted"'""")
    }

    private suspend fun assertTimeout(directory: Path, command: String) {
        val timed = CheckDataSourceImpl(testThreads.io, timeoutMillis = 1_500L)
        val result = timed.run(directory.toString(), command)
        assertNull(result.exitCode)
        assertTrue("Превышено время" in result.diagnostic)
    }

    @Test
    fun cancellationPreservesTheCauseAndTerminatesTheChildProcess() = exercise { directory ->
        assertCancellation(directory, "$program spawn")
    }

    @Test
    fun strictLaunchPreservesCancellationAndStopsDescendants() = withStrictLaunch { directory ->
        assertCancellation(directory, """$program spawn '"quoted"'""")
    }

    private suspend fun CoroutineScope.assertCancellation(directory: Path, command: String) {
        val ready = directory.resolve("ready")
        val cause = CancellationException("cancel local verification")
        var observed: CancellationException? = null
        val job = launch {
            try {
                check.run(directory.toString(), command)
            } catch (exception: CancellationException) {
                observed = exception
                throw exception
            }
        }
        while (!Files.exists(ready)) delay(20L)
        val handles = Files.readAllLines(directory.resolve("pids")).map {
            ProcessHandle.of(it.toLong()).orElseThrow()
        }
        try {
            job.cancel(cause)
            job.join()
            // JVM coroutine stack-trace recovery may wrap the original exception.
            val chain = generateSequence<Throwable>(assertNotNull(observed)) { it.cause }
            assertSame(cause, chain.last())
            assertTrue(handles.none { it.isAlive })
        } finally {
            handles.filter { it.isAlive }.forEach { it.destroyForcibly() }
        }
    }

    private fun exercise(block: suspend CoroutineScope.(Path) -> Unit) = runBlocking {
        val directory = Files.createTempDirectory("local verification ").toRealPath()
        try {
            withTimeout(20_000L) { block(directory) }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    /** A plain JVM subprocess avoids relying on the host shell or platform-specific commands. */
    private object Worker {

        @JvmStatic
        fun main(args: Array<String>) {
            when (args.first()) {
                "echo" -> {
                    checkNotNull(System.getenv("PATH"))
                    check(System.getenv().keys.none { it.contains("TOKEN") || it.endsWith("_OPTIONS") })
                    println("tool paths only")
                    println(File("marker.txt").readText())
                    println(File(".").canonicalPath)
                    println(File(".").canonicalFile.toURI().toASCIIString())
                    println(args.drop(1).joinToString("|"))
                    System.err.println("stderr line")
                }
                "fail" -> {
                    repeat(2_000) { println("x".repeat(100)) }
                    println("password=placeholder-value")
                    System.err.println("Authorization: Bearer sample-auth-code")
                    error("final diagnostic")
                }
                "compile" -> {
                    // Split the diagnostic across the first 64 KiB boundary, then evict it from the tail.
                    print("x".repeat(65_529) + "\n")
                    val source = File("Index.java").canonicalPath
                    println("$source:17: error: cannot find symbol Authorization: sample-auth-code")
                    repeat(2_000) { println("y".repeat(100)) }
                    error("final diagnostic")
                }
                "sleep" -> Thread.sleep(30_000L)
                "spawn" -> {
                    val child = ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                        "-cp", System.getProperty("java.class.path"), Worker::class.java.name, "sleep",
                    ).start()
                    File("pids").writeText("${ProcessHandle.current().pid()}\n${child.pid()}")
                    File("ready").createNewFile()
                    child.waitFor()
                }
            }
        }
    }
}
