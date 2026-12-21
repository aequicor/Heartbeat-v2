package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SnapshotExclusionsTest {

    @Test
    fun singleStarMatchesOneLevelAndOnlyDirectories() {
        val rules = SnapshotExclusions(setOf("*/.tmp", "*/build", "modules/app-?/gen-*"))
        assertTrue(rules.excludes("app/.tmp/state", directory = false))
        assertTrue(rules.excludes("lib/build", directory = true))
        assertTrue(rules.excludes("modules/app-a/gen-java/src/Foo.kt", directory = false))
        assertFalse(rules.excludes("modules/app-aa/gen-java", directory = true))
        assertFalse(rules.excludes("lib/build", directory = false))
        assertFalse(rules.excludes("build/item", directory = false))
        assertFalse(rules.excludes("lib/buildSrc/src", directory = true))
        assertFalse(rules.excludes("features/lib/build", directory = true))
    }

    @Test
    fun doubleStarCanConsumeZeroOrManyLevelsWhileLiteralPathsStayRootRelative() {
        val rules = SnapshotExclusions(setOf("**/cache", "app/**/gen/**/out", "tmp-*", "logs", "data.bin"))
        for (path in listOf("cache", "a/b/cache", "app/gen/out", "app/a/gen/b/gen/c/out", "a/tmp-x", "logs")) {
            assertTrue(rules.excludes(path, directory = true), path)
        }
        assertTrue(rules.excludes("data.bin", directory = false))
        assertFalse(rules.excludes("a/logs/a", directory = false))
        assertFalse(rules.excludes("app/gen/src", directory = true))
        assertFalse(rules.excludes("skills/cache/SKILL.md", directory = false))
        assertFalse(rules.excludes(".heartbeat/cache", directory = true))
    }

    @Test
    fun patternsArePortableAndCannotEscapeTheProject() {
        assertEquals("**/cache", SnapshotExclusions.normalize(""" **\cache/ """))
        for (raw in listOf("../*/out", "**/../out", "C:/*/out", "/*/out", "skills/*", ".heartbeat/**", "**")) {
            assertFailsWith<IllegalStateException>(raw) { SnapshotExclusions.normalize(raw) }
        }
    }
}
