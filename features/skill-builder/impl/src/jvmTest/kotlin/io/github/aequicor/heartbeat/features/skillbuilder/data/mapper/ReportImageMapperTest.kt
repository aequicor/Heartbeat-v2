package io.github.aequicor.heartbeat.features.skillbuilder.data.mapper

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertNotNull

class ReportImageMapperTest {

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
