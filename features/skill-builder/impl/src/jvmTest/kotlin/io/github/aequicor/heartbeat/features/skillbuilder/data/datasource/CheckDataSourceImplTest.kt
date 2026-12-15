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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class CheckDataSourceImplTest {

    private val check = CheckDataSourceImpl(Dispatchers.IO)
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
        val timed = CheckDataSourceImpl(Dispatchers.IO, timeoutMillis = 1_500L)
        val result = timed.run(directory.toString(), "$program sleep")
        assertNull(result.exitCode)
        assertTrue("Превышено время" in result.diagnostic)
    }

    @Test
    fun cancellationPreservesTheCauseAndTerminatesTheChildProcess() = exercise { directory ->
        val ready = directory.resolve("ready")
        val cause = CancellationException("cancel local verification")
        var observed: CancellationException? = null
        val job = launch {
            try {
                check.run(directory.toString(), "$program spawn")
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
                    check(System.getenv("PATH") != null)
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
