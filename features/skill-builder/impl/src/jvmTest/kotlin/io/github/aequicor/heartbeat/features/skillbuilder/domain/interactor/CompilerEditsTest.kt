package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.toCompactPatch
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource.Trial
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Artifacts
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class CompilerEditsTest {

    private val file = "shop/src/main/kotlin/Price.kt"
    private val target = "gradle:shop:test"
    private val previous = "package shop\nval value = 3\n"
    private val source = "package shop\nval value = price\n"
    private val site = CompilerSite(file, 2, "e: ./$file:2:13 Unresolved reference 'price'.", target)
    private val edits = CompilerEdits(site, source)
    private val snapshot = ExecutionSnapshot(
        Experiment("shop"), "hash", availableChecks = listOf(target),
        usesOriginalPrompt = true, repairCompilation = true,
    )
    private val change = Artifacts(listOf(file), toCompactPatch(file, previous, source))
    private val failure = VerificationOutcome(VerificationOutcome.Automatic, false, site.diagnostic, target = target)

    @Test
    fun onlyConfirmedDiagnosticsAtIntroducedLinesAreEligible() {
        assertEquals(listOf(site), CompilerSite.find(snapshot, change, listOf(failure)))
        val alternatives = listOf(
            failure.copy(detail = "BUILD FAILED"),
            failure.copy(detail = "e: ./$file:1:1 Invalid package"),
            failure.copy(detail = "e: ./elsewhere/Hidden.kt:2:1 Error"),
            failure.copy(passed = true), failure.copy(passed = null), failure.copy(control = true),
            failure.copy(target = "invented"), failure.copy(attempt = 2),
        )
        alternatives.forEach {
            assertEquals(emptyList(), CompilerSite.find(snapshot, change, listOf(it)), it.toString())
        }
        assertEquals(emptyList(), CompilerSite.find(snapshot, change.copy(compactOmitted = true), listOf(failure)))
        assertEquals(emptyList(), CompilerSite.find(snapshot.copy(repairCompilation = false), change, listOf(failure)))
        assertEquals(emptyList(), CompilerSite.find(snapshot.copy(usesOriginalPrompt = false), change, listOf(failure)))
    }

    @Test
    fun windowsKotlinDiagnosticResolvesOnlyUnderTheRecordedProject() {
        val root = """C:\Users\dev\StudioProjects\aurora compose"""
        val path = "shared/src/commonMain/kotlin/ru/aequicor/uikit/components/dropdown/AuroraDropdownTrigger.kt"
        val error = ":70:17 Unresolved reference 'StateDescription'."
        val body = "\n".repeat(69) + "                StateDescription = value\n"
        val patch = Artifacts(listOf(path), toCompactPatch(path, null, body))
        val expected = CompilerSite(path, 70, "e: ./$path$error", target)
        val prefix = "file:///C:/Users/dev/StudioProjects/aurora%20compose"
        val diagnostic = "e: $prefix/$path$error"
        for (name in listOf("$prefix/$path", "$root/$path".replace('/', '\\'), "./$path")) {
            val row = failure.copy(detail = "e: $name$error")
            assertEquals(listOf(expected), CompilerSite.find(snapshot, patch, listOf(row), root))
        }
        val brief = failure.copy(detail = "Compilation error. See log for more details")
        assertEquals(listOf(expected), CompilerSite.find(snapshot, patch, listOf(brief), root, diagnostic))
        for (untrusted in listOf("$prefix-other/$path", "$prefix/../$path", "$prefix/%2E%2E/$path",
            "$prefix/%2f$path", "file://other/$path", "https://example.org/$path", "D:/elsewhere/$path")) {
            val row = failure.copy(detail = "e: $untrusted$error")
            assertTrue(CompilerSite.find(snapshot, patch, listOf(row), root).isEmpty(), untrusted)
        }
        for (row in listOf(brief.copy(passed = true), brief.copy(passed = null), brief.copy(attempt = 2),
            brief.copy(target = "other"), failure.copy(detail = "e: ./outside.kt$error"))) {
            assertTrue(CompilerSite.find(snapshot, patch, listOf(row), root, diagnostic).isEmpty())
        }
    }

    @Test
    fun replacementsRequireTheDiagnosticAndCannotSupplyPathsCommandsOrEmptyLines() {
        assertTrue("2 | val value = price" in assertNotNull(edits.request()).text)
        assertEquals("package shop\nval value = cost\n", edits.apply(
            """{"edits":[{"line":2,"replacement":"val value = cost"}]}""",
        ))
        listOf(
            """{"path":"/tmp/file","edits":[{"line":2,"replacement":"output"}]}""",
            """{"edits":[{"line":1,"replacement":"other"}]}""",
            """{"edits":[{"line":2,"replacement":"a"},{"line":2,"replacement":"b"}]}""",
            """{"edits":[{"line":2,"replacement":"// disabled"}]}""",
            """{"edits":[{"line":2,"replacement":""}]}""",
            """{"edits":[]}""", "not JSON",
        ).forEach { assertNull(edits.apply(it), it) }
    }

    @Test
    fun testsAllowOnlyExplicitTypeArgumentsAndPreserveNewlines() {
        val input = "fun sample() {\r\n    checkList(listOf(1), actual)\r\n}\r\n"
        val test = CompilerEdits(
            site.copy(path = "lib/src/test/kotlin/Sample.kt", diagnostic = "Type inference failed for receiver type."),
            input,
        )
        val corrected = test.apply(
            """{"edits":[{"line":2,"replacement":"    checkList(listOf<Number>(1), actual)"}]}""",
        )
        assertEquals(input.replace("listOf(", "listOf<Number>("), corrected)
        assertNull(test.apply("""{"edits":[{"line":2,"replacement":"    checkList(listOf(2), actual)"}]}"""))
        assertNull(test.apply("""{"edits":[{"line":2,"replacement":"    return"}]}"""))
    }

    @Test
    fun onlyAnExistingCompatibleSelectorCanChangeAndTheAssertionMustStayIntact() {
        val test = site.copy(
            path = "lib/LabelsTest.kt",
            diagnostic = "Unresolved reference 'assertMissing' on receiver of type 'Items'.",
        )
        val input = "findItemByLabel(other).click()\nfindAllItemsByLabel(title).assertMissing()"
        val fix = CompilerEdits(test, input)
        fun answer(line: String) = """{"edits":[{"line":2,"replacement":"$line"}]}"""
        val corrected = answer("findItemByLabel(title).assertMissing()")
        assertEquals(input.replace("findAllItems", "findItem"), fix.apply(corrected))
        assertNull(fix.apply(answer("findItemByLabel(other).assertMissing()")))
        assertNull(fix.apply(answer("findItemByLabel(title).assertPresent()")))
        assertNull(fix.apply(answer("skipItemByLabel(title).assertMissing()")))
        assertNull(CompilerEdits(test, input.replace("findItemByLabel", "locate")).apply(corrected))
    }

    @Test
    fun unchangedKotlinCallerIdentifiesOneChangedDeclarationButIsNeverAnEditTarget() = runBlocking {
        val test = "shop/src/test/kotlin/PriceTest.kt"
        val caller = "shop/src/test/kotlin/CartTest.kt"
        val old = "fun total(\n    output: () -> Unit,\n) = output()"
        val proposed = old.replace(") = output()", "    rate: Int = 1,\n) = output()")
        val testSource = "checkList(listOf(1), actual)"
        val artifacts = Artifacts(
            listOf(file, test), toCompactPatch(file, old, proposed) + toCompactPatch(test, null, testSource),
        )
        val diagnostic = failure.copy(detail = """
            e: ./$caller:1:1 No value passed for parameter 'output'.
            e: ./$test:1:1 Type inference failed.
        """.trimIndent())
        val sites = CompilerSite.find(snapshot, artifacts, listOf(diagnostic))
        val type = Trial::class.java
        val trial = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            assertEquals("originalTest", method.name)
            assertEquals(caller, args[0])
            "total { action() }"
        } as Trial
        val sources = mapOf(file to proposed, test to testSource)
        assertEquals(sources.keys, sites.sourcePaths(artifacts))
        val resolved = sites.resolve(trial, artifacts, sources)
        assertEquals(listOf(file, test), resolved.map { it.path })
        val batch = CompilerEdits.Batch(resolved, sources)
        assertTrue("Source 2" in assertNotNull(batch.request()).body)
        val response = """
            {"files":[
              {"source":1,"edits":[{"line":2,"replacement":"    rate: Int = 1,"},
                                   {"line":3,"replacement":"    output: () -> Unit,"}]},
              {"source":2,"edits":[{"line":1,"replacement":"checkList(listOf<Number>(1), actual)"}]}
            ]}
        """.trimIndent()
        val patched = assertNotNull(batch.apply(response))
        assertEquals(sources.keys, patched.keys)
        assertTrue("rate: Int = 1,\n    output:" in patched.getValue(file))
        assertNull(batch.apply(response.replace("Number>(1)", "Number>(2)")))
        assertNull(batch.apply(response.replace("\"source\":2", "\"source\":1")))
        assertNull(batch.apply(response.replace("\"source\":1", "\"source\":3")))
    }
}
