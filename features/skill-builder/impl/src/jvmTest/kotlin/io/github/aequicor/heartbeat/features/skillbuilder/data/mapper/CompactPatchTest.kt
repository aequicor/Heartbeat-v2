package io.github.aequicor.heartbeat.features.skillbuilder.data.mapper

import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.runBlocking

class CompactPatchTest {

    private val testThreads = SkillTestDispatchers()

    @Test
    fun evaluationReplaysFilesWithoutLosingTerminatorsOrConflatingEmptyFilesWithDeletion() {
        val lines = (1..30).joinToString("\r\n")
        val before = mapOf("removed" to "", "created" to null, "text" to lines, "new file" to null)
        val edited = lines.replace("10\r\n", "ten\r\n").replace("29\r\n30", "last")
        val after = mapOf("removed" to null, "created" to "", "text" to edited, "new file" to "body")
        val patch = after.keys.joinToString("") { toCompactPatch(it, before[it], after[it]) }
        val result = ExecutionResult.Artifacts(changedFiles = before.keys.toList(), implementationDiff = patch)
        assertEquals(after, result.toReplayFiles(before))
        assertFailsWith<IllegalStateException> { result.toReplayFiles(before + ("text" to "different")) }
        assertFailsWith<IllegalStateException> { result.copy(compactOmitted = true).toReplayFiles(before) }
        assertFailsWith<IllegalStateException> {
            result.copy(compactDiff = patch.replace("a/removed", "a/other")).toReplayFiles(before)
        }
    }

    @Test
    fun hunksUseAbsoluteLineNumbersAndThreeLinesOfContext() {
        val before = (1..25).joinToString("") { "$it\n" }
        val after = before.replace("5\n6", "A\nB\n6").replace("\n20\n", "\n")
        val patch = toCompactPatch("test.txt", before, after)
        assertEquals(
            "diff --git a/test.txt b/test.txt\n--- a/test.txt\n+++ b/test.txt\n" +
                "@@ -2,7 +2,8 @@\n 2\n 3\n 4\n-5\n+A\n+B\n 6\n 7\n 8\n" +
                "@@ -17,7 +18,6 @@\n 17\n 18\n 19\n-20\n 21\n 22\n 23\n",
            patch,
        )
    }

    @Test
    fun additionsDeletionsAndEmptyFilesHaveDistinctHeaders() {
        assertEquals(
            "diff --git a/run b/run\nnew file mode 100755\n--- /dev/null\n+++ b/run\n" +
                "@@ -0,0 +1,1 @@\n+line\n\\ No newline at end of file\n",
            toCompactPatch("run", null, "line", executable = true),
        )
        assertEquals(
            "diff --git a/a b/a\ndeleted file mode 100644\n--- a/a\n+++ /dev/null\n" +
                "@@ -1,1 +0,0 @@\n-text\r\n",
            toCompactPatch("a", "text\r\n", null),
        )
        assertTrue("new file mode" in toCompactPatch("empty", null, ""))
        assertTrue("deleted file mode" in toCompactPatch("empty", "", null))
        assertTrue(toCompactPatch("same", "text", "text").isEmpty())
        assertEquals(
            "diff --git a/test b/test\n--- a/test\n+++ b/test\n" +
                "@@ -1,1 +1,1 @@\n-line\n\\ No newline at end of file\n+line\n",
            toCompactPatch("test", "line", "line\n"),
        )
    }

    @Test
    fun keepsWholeFileDiffAndDigestForDisplayAndSendsOnlyChangesToReviewer() = runBlocking {
        val content = (1..20).joinToString("") { "строка $it\n" }
        val updated = content.replace("строка 10", "исправлено")
        val artifacts = capture(mapOf("file.txt" to content), transactional = false) { project ->
            Files.writeString(project.resolve("file.txt"), updated)
        }
        val compact = assertNotNull(artifacts.compactDiff)
        assertTrue("-строка 1\n" in artifacts.implementationDiff)
        assertTrue("+строка 1\n" in artifacts.implementationDiff)
        assertEquals(toCompactPatch("file.txt", content, updated), compact)
        assertFalse("строка 1\n" in compact)
        assertFalse(artifacts.omittedFiles || artifacts.compactOmitted)
        assertTrue(artifacts.missing.isEmpty())
        val hash = MessageDigest.getInstance("SHA-256").digest(artifacts.implementationDiff.toByteArray())
        assertEquals(HexFormat.of().formatHex(hash), artifacts.sha256)
    }

    @Test
    fun completeHunksAreStoredOnlyOnceWhenTheWholeFilePairsOverflow() = runBlocking {
        val content = (1..40_000).joinToString("") { "line $it " + "x".repeat(10) + "\n" }
        val original = mapOf("a.txt" to content, "b.txt" to content, "c.txt" to content)
        val artifacts = capture(original) { root ->
            original.keys.forEach { name ->
                Files.writeString(root.resolve(name), content.replace("line 1234 ", "changed 1234 "))
            }
        }
        assertNull(artifacts.compactDiff)
        assertEquals(original.keys.toList(), artifacts.changedFiles)
        assertFalse(artifacts.omittedFiles || artifacts.compactOmitted)
        assertTrue(artifacts.implementationDiff.length < 1_000)
        assertEquals(3, artifacts.implementationDiff.lines().count { it.startsWith("+changed 1234 ") })
    }

    @Test
    fun codeAboveThePreviousFileAndDiffLimitsIsCapturedCompletely() = runBlocking {
        val content = (1..9_000).joinToString("") { "line $it\n" }
        val updated = content.replace("line 4500", "changed 4500")
        val artifacts = capture(mapOf("big.txt" to content)) {
            Files.writeString(it.resolve("big.txt"), updated)
        }
        assertEquals(listOf("big.txt"), artifacts.changedFiles)
        assertTrue(artifacts.implementationDiff.length > 131_072)
        assertNotNull(artifacts.compactDiff)
        assertFalse(artifacts.omittedFiles)
        assertFalse(artifacts.compactOmitted)
    }

    @Test
    fun skipsPrivateBinaryAndOversizedContentInBothRepresentations() = runBlocking {
        val privateText = "password=" + "x".repeat(32)
        val files = mapOf("AGENTS.md" to "existing", "removed.txt" to "before", "empty.txt" to "")
        val artifacts = capture(files, config = mapOf("AGENTS.md" to "tested configuration")) { root ->
            Files.delete(root.resolve("removed.txt"))
            Files.delete(root.resolve("empty.txt"))
            Files.createFile(root.resolve("added.txt"))
            Files.writeString(root.resolve("changed.txt"), "new data")
            Files.writeString(root.resolve("secret.txt"), privateText)
            Files.writeString(root.resolve("big.txt"), "x".repeat(1_048_577))
            Files.write(root.resolve("binary"), byteArrayOf(1, 0, 2))
            Files.write(root.resolve("invalid"), byteArrayOf(0xFF.toByte()))
        }
        assertEquals(mapOf("AGENTS.md" to "existing"), artifacts.configurationBefore)
        assertEquals(setOf("removed.txt", "empty.txt", "added.txt", "changed.txt"), artifacts.changedFiles.toSet())
        assertFalse(artifacts.omittedFiles || artifacts.compactOmitted)
        val compact = assertNotNull(artifacts.compactDiff)
        assertTrue("--- /dev/null\n+++ b/added.txt" in compact)
        assertTrue("--- a/empty.txt\n+++ /dev/null" in compact)
        for (text in listOf(artifacts.implementationDiff, compact)) {
            assertFalse(privateText in text)
            assertFalse("secret.txt" in text || "big.txt" in text || "AGENTS.md" in text)
        }
    }

    @Test
    fun oversizedFilesAreSkippedWithoutMarkingTheReportIncomplete() = runBlocking {
        val artifacts = capture(mapOf("a" to "a".repeat(1_048_577))) {
            Files.writeString(it.resolve("a"), "b".repeat(1_048_577))
            Files.writeString(it.resolve("z"), "ok\n")
        }
        assertFalse(artifacts.omittedFiles || artifacts.compactOmitted)
        assertNotNull(artifacts.compactDiff)
        assertEquals(listOf("z"), artifacts.changedFiles)
        assertFalse("--- a/a\n" in artifacts.implementationDiff)
        assertTrue("+ok\n" in artifacts.implementationDiff)
    }

    @Test
    fun manyFilesAreBoundedAndOnlyActualNoChangeGetsTheNoChangeNotice() = runBlocking {
        val thirtyThree = capture { root ->
            repeat(33) { Files.writeString(root.resolve("$it.txt"), "value") }
        }
        assertEquals(33, thirtyThree.changedFiles.size)
        assertFalse(thirtyThree.omittedFiles || thirtyThree.compactOmitted)
        val many = capture { root ->
            repeat(513) { Files.writeString(root.resolve("$it.txt"), "value") }
        }
        assertEquals(512, many.changedFiles.size)
        assertTrue(many.omittedFiles)
        val none = capture { }
        assertFalse(none.omittedFiles)
        assertTrue(none.missing.any { "не изменил" in it })
        val hidden = capture { root -> Files.write(root.resolve("binary"), byteArrayOf(0)) }
        assertFalse(hidden.omittedFiles)
        assertTrue(hidden.missing.any { "не изменил" in it })
    }

    private suspend fun capture(
        initial: Map<String, String> = mapOf(),
        transactional: Boolean = true,
        config: Map<String, String?> = mapOf(),
        edit: (Path) -> Unit,
    ): ExecutionResult.Artifacts {
        val parent = Files.createTempDirectory("compact-check-").toRealPath()
        try {
            val project = Files.createDirectory(parent.resolve("project"))
            val root = project.toString()
            initial.forEach { (name, content) -> Files.writeString(project.resolve(name), content) }
            val workspace = WorkspaceDataSourceImpl(
                testThreads.io, ProjectSettingsDataSourceImpl(testThreads.io), parent.resolve("tmp"),
            )
            val fingerprint = workspace.fingerprint(root)
            val folder = workspace.temporary(root)
            try {
                workspace.prepare(folder, root, fingerprint, transactional = transactional)
                val trial = workspace.variant(folder, config)
                edit(project)
                if (!transactional) trial.edited(initial.keys)
                val result = trial.capture()
                workspace.recover(folder, root, fingerprint, applied = false)
                assertEquals(fingerprint, workspace.fingerprint(root))
                return result
            } finally {
                workspace.clean(folder)
            }
        } finally {
            parent.toFile().deleteRecursively()
        }
    }
}
