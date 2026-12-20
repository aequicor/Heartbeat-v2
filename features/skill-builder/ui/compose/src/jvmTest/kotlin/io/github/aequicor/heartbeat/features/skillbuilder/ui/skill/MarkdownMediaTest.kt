package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import java.nio.file.Files
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class MarkdownMediaTest {

    private val pixel = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
    )

    @Test
    fun savedLinkOpensWithoutAccessToOriginal() = runBlocking {
        val target = "C:/Users/test/arbitrary/output/missing.png"
        val media = MarkdownMedia(null, SkillDispatchers(Dispatchers.IO, Dispatchers.Default))
            .forReport(mapOf(target to Base64.getEncoder().encodeToString(pixel)))
        assertNotNull(media.image(target))
        Unit
    }

    @Test
    fun legacyEmptySavedImageFallsBackToExistingQwenScreenshot() {
        runBlocking {
            val original = System.getProperty("user.home")
            val home = Files.createTempDirectory("heartbeat-media-home-")
            try {
                System.setProperty("user.home", home.toString())
                val screenshot = home.resolve(".qwen/tmp/aurora_dropdown_page.png")
                Files.createDirectories(screenshot.parent)
                Files.write(screenshot, pixel)
                val media = MarkdownMedia(null, SkillDispatchers(Dispatchers.IO, Dispatchers.Default))
                    .forReport(mapOf(screenshot.toUri().toString() to ""))

                assertNotNull(media.image(screenshot.toUri().toString()))
            } finally {
                if (original == null) System.clearProperty("user.home") else System.setProperty("user.home", original)
                home.toFile().deleteRecursively()
            }
        }
    }
}
