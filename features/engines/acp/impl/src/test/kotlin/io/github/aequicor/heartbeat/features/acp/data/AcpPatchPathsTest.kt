package io.github.aequicor.heartbeat.features.acp.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AcpPatchPathsTest {

    @Test
    fun readsEveryFileFromAnApplyPatchPayload() {
        val input = buildJsonObject {
            put(
                "patch",
                """
                *** Begin Patch
                *** Update File: shared/src/App.kt
                @@
                -old
                +new
                *** Add File: docs/notes.md
                +note
                *** Delete File: legacy/Old.kt
                *** End Patch
                """.trimIndent(),
            )
        }

        assertEquals(
            listOf("shared/src/App.kt", "docs/notes.md", "legacy/Old.kt"),
            input.patchPaths(),
        )
    }

    @Test
    fun readsMoveTargetsAndDoubleEncodedNewlines() {
        val input = buildJsonObject {
            put("input", "*** Begin Patch\\n*** Update File: a/Old.kt\\n*** Move to: b/New.kt\\n*** End Patch")
        }

        assertEquals(listOf("a/Old.kt", "b/New.kt"), input.patchPaths())
    }

    @Test
    fun ignoresPayloadsWithoutPatchMarkers() {
        val input = buildJsonObject {
            put("file_path", "src/App.kt")
            put("command", "echo hello")
        }

        assertTrue(input.patchPaths().isEmpty())
    }
}
