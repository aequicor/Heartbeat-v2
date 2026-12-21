package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotExclusion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotScope
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.runBlocking

class ProjectSettingsDataSourceImplTest {

    private val testThreads = SkillTestDispatchers()

    @Test
    fun extendExclusionsMergesValidatedPathsWithoutOverwritingExistingConfig() = runBlocking {
        val parent = Files.createTempDirectory("heartbeat-settings-").toRealPath()
        try {
            val project = Files.createDirectory(parent.resolve("project"))
            listOf("build", "tmp", "cache", "src").forEach { Files.createDirectories(project.resolve(it)) }
            Files.writeString(project.resolve("AGENTS.md"), "Правила проекта")
            Files.createDirectories(project.resolve("skills/demo"))
            Files.writeString(project.resolve("skills/demo/SKILL.md"), "Инструкция")
            val source = ProjectSettingsDataSourceImpl(testThreads.io)
            source.saveSettings(
                project.toString(),
                ProjectSettings(listOf(SnapshotExclusion("cache", SnapshotScope.Private))),
            )
            val candidates = listOf(
                "build", "tmp", "build", "../outside", "AGENTS.md", "skills", "skills/demo",
                ".heartbeat", "missing",
            )

            assertEquals(listOf("build", "tmp"), source.validateExclusions(project.toString(), candidates))

            val updated = source.extendExclusions(project.toString(), candidates)
            assertEquals(
                listOf(
                    SnapshotExclusion("build", SnapshotScope.Public),
                    SnapshotExclusion("cache", SnapshotScope.Private),
                    SnapshotExclusion("tmp", SnapshotScope.Public),
                ),
                updated.exclusions,
            )
            assertEquals(updated, source.settings(project.toString()))
            val public = Files.readString(project.resolve(".heartbeat/pub/skill-builder.json"))
            val private = Files.readString(project.resolve(".heartbeat/private/skill-builder.json"))
            assertTrue("build" in public && "tmp" in public && "cache" !in public)
            assertTrue("cache" in private && "build" !in private)
            assertEquals(updated, source.extendExclusions(project.toString(), listOf("build", "tmp")))
        } finally {
            parent.toFile().deleteRecursively()
        }
    }

    @Test
    fun extendExclusionsRefusesBrokenConfigWithoutChangingIt() = runBlocking {
        val parent = Files.createTempDirectory("heartbeat-settings-").toRealPath()
        try {
            val project = Files.createDirectory(parent.resolve("project"))
            Files.createDirectories(project.resolve("build"))
            val config = project.resolve(".heartbeat/pub/skill-builder.json")
            Files.createDirectories(config.parent)
            Files.writeString(config, "{ broken")
            val source = ProjectSettingsDataSourceImpl(testThreads.io)

            assertTrue(runCatching {
                source.extendExclusions(project.toString(), listOf("build"))
            }.isFailure)
            assertEquals("{ broken", Files.readString(config))
        } finally {
            parent.toFile().deleteRecursively()
        }
    }
}
