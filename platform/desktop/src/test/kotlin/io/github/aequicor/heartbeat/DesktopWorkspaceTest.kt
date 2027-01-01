package io.github.aequicor.heartbeat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import dev.zacsweers.metro.createGraphFactory
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.di.DesktopGraph
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Image
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** Exercise the production Metro graph and renderers with an empty, isolated application profile. */
@OptIn(ExperimentalTestApi::class)
class DesktopWorkspaceTest {
    @get:Rule
    val profile = TemporaryFolder()

    @Test
    fun navigateWithTheRealShellAndKeepAnUnsentDraft() {
        val graph = createGraphFactory<DesktopGraph.Factory>().create(profile.root.absolutePath)
        graph.databaseInitializer.initialize()
        val lifecycle = LifecycleRegistry()
        try {
            runDesktopComposeUiTest(1280, 840) {
                val shell = runOnUiThread {
                    lifecycle.resume()
                    graph.shellComponentFactory.create(
                        DefaultComponentContext(lifecycle), dispatcher = Dispatchers.Main,
                    )
                }
                var appearance by mutableStateOf(HbAppearance.Light)
                setContent { DesktopWorkspace(graph, shell, appearance, FontFamily.Monospace) }
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodes(hasTestTag("chat-input")).fetchSemanticsNodes().isNotEmpty()
                }
                val input = onNodeWithTag("chat-input")
                input.assertIsDisplayed().performTextInput("Проверить экспорт **отчёта**")
                assertWordmarkIsReadable()
                snapshot("studio-light")
                runOnIdle { appearance = HbAppearance.Dark }
                input.assertTextContains("Проверить экспорт", substring = true)
                assertWordmarkIsReadable()
                snapshot("studio-dark")
                open("Настройки")
                onNodeWithText("Найти настройку").assertIsDisplayed()
                snapshot("settings-dark")
                open("Мастер скилов")
                snapshot("wizard-dark")
                runOnIdle { appearance = HbAppearance.Light }
                snapshot("wizard-light")
                open("Чат")
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodes(hasText("Проверить экспорт", substring = true)).fetchSemanticsNodes().isNotEmpty()
                }
                input.assertTextContains("Проверить экспорт", substring = true)
                snapshot("studio-return")
            }
        } finally {
            lifecycle.destroy()
            runBlocking {
                graph.aiEngineFacade.dispose()
                graph.appCoroutineScope.coroutineContext.job.cancelAndJoin()
            }
            graph.databaseInitializer.close()
        }
    }

    private fun DesktopComposeUiTest.open(title: String) {
        val tab = hasText(title) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        onNode(tab).performClick()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodes(tab and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        onNode(tab).assertIsSelected()
    }

    private fun DesktopComposeUiTest.assertWordmarkIsReadable() {
        val area = onNodeWithContentDescription("Heartbeat Lab").assertIsDisplayed()
            .fetchSemanticsNode().boundsInWindow
        val frame = onRoot().captureToImage().toPixelMap()
        val paper = frame[area.left.toInt(), area.top.toInt()].luminance()
        val end = area.left.toInt() + area.width.toInt() / 2
        val legible = (area.top.toInt() until area.bottom.toInt()).sumOf { y ->
            (area.left.toInt() until end).count { x ->
                val ink = frame[x, y].luminance()
                (maxOf(ink, paper) + 0.05f) / (minOf(ink, paper) + 0.05f) >= 4.5f
            }
        }
        assertTrue(legible > end - area.left.toInt(), "Wordmark unreadable on the navigation background")
    }

    private fun DesktopComposeUiTest.snapshot(name: String) {
        waitForIdle()
        val folder = System.getenv("HEARTBEAT_DESKTOP_CAPTURE_DIR")?.takeIf { it.isNotBlank() } ?: return
        val target = File(folder).apply { mkdirs() }.resolve("$name.png")
        Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
            checkNotNull(image.encodeToData()).use { data -> target.writeBytes(data.bytes) }
        }
    }
}
