package io.github.aequicor.heartbeat.features.skillbuilder.data.mapper

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertNotNull

class ReportImageMapperTest {

    @Test
    fun resolvesAnyLocalDirectoryOutsideProjectAndTemp() {
        val original = System.getProperty("user.home")
        val tmp = System.getProperty("java.io.tmpdir")
        val home = Files.createTempDirectory("heartbeat-report-").toRealPath()
        try {
            System.setProperty("user.home", home.toString())
            System.setProperty("java.io.tmpdir", home.resolve("tmp").toString())
            val project = Files.createDirectory(home.resolve("project")).toString()
            val audit = Files.createDirectories(home.resolve(".gradle/audit/screens"))
            val picture = Files.createFile(audit.resolve("menu.png"))
            val other = Files.createFile(Files.createDirectory(home.resolve("Кадры 1")).resolve("other.png"))
            kotlin.test.assertEquals(picture, resolveReportImage(picture.toFile().invariantSeparatorsPath, project))
            kotlin.test.assertEquals(other, resolveReportImage(other.toUri().toString(), project))
            kotlin.test.assertEquals(other, resolveReportImage("../Кадры 1/other.png", project))
            kotlin.test.assertNull(resolveReportImage(other.parent.toString(), project))
        } finally {
            System.setProperty("user.home", original)
            System.setProperty("java.io.tmpdir", tmp)
            home.toFile().deleteRecursively()
        }
    }

    @Test
    fun resolvesScreenshotReferencedFromQwenTempDirectory() {
        val original = System.getProperty("user.home")
        val home = Files.createTempDirectory("heartbeat-report-home-")
        try {
            System.setProperty("user.home", home.toString())
            val screenshot = home.resolve(".qwen/tmp/aurora_dropdown_page.png")
            Files.createDirectories(screenshot.parent)
            Files.write(screenshot, byteArrayOf(1, 2, 3))
            val project = Files.createDirectories(home.resolve("project"))

            val resolved = resolveReportImage(screenshot.toUri().toString(), project.toString())

            assertNotNull(resolved)
        } finally {
            if (original == null) System.clearProperty("user.home") else System.setProperty("user.home", original)
            home.toFile().deleteRecursively()
        }
    }
}
