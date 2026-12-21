package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.runBlocking

class ProjectCheckCatalogImplTest {

    private val testThreads = SkillTestDispatchers()

    private val catalog = ProjectCheckCatalogImpl(testThreads.io)
    private val wrapper = if (File.separatorChar == '\\') "gradlew.bat" else "gradlew"

    @Test
    fun heartbeatTargetsUseOneScopedTaskAndStableIds() = exercise { root ->
        root.file(wrapper, "Never execute this file")
        root.file("settings.gradle.kts", """
            include(":platform:desktop", ":platform:android")
            include(
                ":features:skill-builder:ui:compose",
                ":features:skill-builder:impl",
            )
            // include(":unused")
        """.trimIndent())
        root.file("build.gradle.kts", """plugins { kotlin("jvm") apply false }""")
        root.file("platform/desktop/build.gradle.kts", """plugins { id("org.jetbrains.kotlin.jvm") }""")
        root.file("platform/android/build.gradle.kts", """plugins { id("com.android.application") }""")
        root.file("features/skill-builder/ui/compose/build.gradle.kts", """plugins { id("heartbeat-kmp-compose") }""")
        root.file("features/skill-builder/impl/build.gradle.kts", """plugins { id("heartbeat-kmp-universal") }""")
        root.file("unused/build.gradle.kts", """plugins { kotlin("jvm") }""")

        val options = catalog.discover(root.toString())
        assertEquals(3, options.size)
        val ui = options.single { it.scope == "features/skill-builder/ui/compose" }
        assertEquals("gradle:features:skill-builder:ui:compose:jvmTest", ui.id)
        assertEquals("./$wrapper :features:skill-builder:ui:compose:jvmTest", ui.command)
        assertTrue("интерфейса" in ui.name)
        assertEquals("./$wrapper :platform:desktop:test", options.single { it.scope == "platform/desktop" }.command)
        assertEquals(options, catalog.discover(root.toString()))
    }

    @Test
    fun standardKotlinAndGroovyGradleDeclarationsRequireTheLocalWrapper() = exercise { root ->
        root.file("settings.gradle", "include ':lib', ':shared', ':native', ':named'")
        root.file("build.gradle.kts", """plugins { kotlin("jvm") }""")
        root.file("lib/build.gradle", "plugins { id 'java-library' }")
        val kmp = """plugins { kotlin("multiplatform") }"""
        root.file("shared/build.gradle.kts", "$kmp\nkotlin { jvm() }")
        root.file("native/build.gradle.kts", "$kmp\nkotlin { linuxX64() }")
        root.file("named/build.gradle.kts", "$kmp\nkotlin { jvm(\"desktop\") }")
        assertTrue(catalog.discover(root.toString()).isEmpty())

        root.file(wrapper, "")
        val options = catalog.discover(root.toString())
        assertEquals(listOf("", "lib", "shared"), options.map { it.scope })
        assertEquals(listOf(":test", ":lib:test", ":shared:jvmTest"), options.map { it.command.substringAfter(' ') })
    }

    @Test
    fun recognizedNodeScriptsNeverBecomeCommandText() = exercise { root ->
        root.file("package.json", """
            {"name":"name-from-file","scripts":{"test":"SENSITIVE_VALUE && other","lint":"second","build":"third"}}
        """.trimIndent())
        root.file("apps/web/package.json", """{"scripts":{"build":"build-this","lint":"check-this"}}""")
        root.file("apps/web/pnpm-lock.yaml", "")
        root.file("apps/check/package.json", """{"packageManager":"yarn@4.2.0","scripts":{"lint":"SENSITIVE"}}""")
        root.file("apps/admin/package.json", """{"scripts":{"test":"cli"}}""")
        root.file("apps/unused/package.json", """{"scripts":{"run":"no","pretest":"no","test":false}}""")
        root.file("apps/unsafe/package.json", """{"packageManager":"other --arg","scripts":{"test":"cli"}}""")
        val options = catalog.discover(root.toString())
        assertEquals(
            listOf("npm run test", "npm --prefix apps/admin run test", "yarn --cwd apps/check run lint",
                "pnpm --dir apps/web run build"),
            options.map { it.command },
        )
        assertFalse(options.toString().contains("SENSITIVE"))
        assertFalse(options.toString().contains("name-from-file"))
    }

    @Test
    fun workspaceLockfileSelectsManagerAndInvalidScriptsAreSkipped() = exercise { root ->
        root.file("yarn.lock", "")
        root.file("packages/ui/package.json", """{"scripts":{"test":"run","build":"also"}}""")
        root.file("packages/fallback/package.json", """{"scripts":{"test":"   ","lint":"run"}}""")
        root.file("packages/invalid/package.json", "{broken")
        root.file("packages/oversized/package.json", " ".repeat(150_000) + """{"scripts":{"test":"script"}}""")

        val options = catalog.discover(root.toString())
        assertEquals(listOf("yarn --cwd packages/fallback run lint", "yarn --cwd packages/ui run test"),
            options.map { it.command })
    }

    @Test
    fun skipsPrivateBuildHiddenAndUnsafeNamesAndNeverOpensArchives() = exercise { root ->
        val contents = """{"scripts":{"test":"no"}}"""
        for (path in listOf("a/build", ".git", "private/app", ".heartbeat/private", "a/.config", "node_modules/x",
            "bad name", "app;id", "-option", "secrets", "a/credentials")) {
            root.file("$path/package.json", contents)
        }
        root.file("package.zip", contents)
        root.file("archive.jar", contents)
        root.file(wrapper, "")
        root.file("settings.gradle.kts", "include(\":lib;id\", \"../secrets\", \":private:app\")")
        root.file("lib;id/build.gradle.kts", """plugins { kotlin("jvm") }""")
        root.file("private/app/build.gradle.kts", """plugins { kotlin("jvm") }""")

        assertTrue(catalog.discover(root.toString()).isEmpty())
        assertTrue(catalog.discover("zip:invalid").isEmpty())
        assertTrue(catalog.discover("").isEmpty())
        assertTrue(catalog.discover(root.resolve("missing").toString()).isEmpty())
    }

    @Test
    fun symbolicLinksToOtherManifestsFoldersAndWrappersAreNotFollowed() = exercise { root ->
        if (File.separatorChar == '\\') return@exercise
        val other = root.resolve(".outside")
        other.file("package.json", """{"scripts":{"test":"script"}}""")
        other.file(wrapper, "script")
        Files.createSymbolicLink(root.resolve("other"), other)
        Files.createSymbolicLink(root.resolve("package.json"), other.resolve("package.json"))
        Files.createSymbolicLink(root.resolve(wrapper), other.resolve(wrapper))
        root.file("build.gradle.kts", "plugins { java }")

        assertTrue(catalog.discover(root.toString()).isEmpty())
        assertTrue(catalog.discover(root.resolve("other").toString()).isEmpty())
    }

    private fun Path.file(name: String, content: String) {
        val path = resolve(name)
        Files.createDirectories(path.parent)
        Files.writeString(path, content)
    }

    private fun exercise(block: suspend (Path) -> Unit) = runBlocking {
        val directory = Files.createTempDirectory("project-check-catalog-").toRealPath()
        try {
            block(directory)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
