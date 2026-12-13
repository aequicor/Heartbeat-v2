package io.github.aequicor.heartbeat.uikitsandbox.harness

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbDensity
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.uikitsandbox.kit.KitMetrics
import io.github.aequicor.heartbeat.uikitsandbox.preview.UiKitPreviewHost
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitEntry
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistry
import org.jetbrains.skia.EncodedImageFormat
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.ceil

data class UiKitCaptureOptions(
    val id: String,
    val state: String? = null,
    val width: Int = 1000,
    val appearance: HbAppearance = HbAppearance.Light,
    val density: HbDensity = HbDensity.Dense,
    val rtl: Boolean = false,
    val reducedMotion: Boolean = false,
    val output: Path,
)

data class UiKitCaptureResult(
    val stateImages: Map<String, Path>,
    val contactSheet: Path,
    val index: Path,
)

/**
 * Headless capture of a kit element and of the whole catalog.
 *
 * Rendering uses `ImageComposeScene`, the same API as the existing golden screenshots, so the
 * capture runs without a window. Each scene is rendered three times: composition, a short frame to
 * apply the state interaction, and a settled frame for motion. The last frame is written as PNG.
 */
@OptIn(ExperimentalComposeUiApi::class)
object UiKitCapture {

    fun capture(repoRoot: Path, registry: UiKitRegistry, options: UiKitCaptureOptions): UiKitCaptureResult {
        val entry = registry.entry(options.id)
            ?: throw IllegalArgumentException(
                "Unknown kit id '${options.id}'. Known ids: ${registry.entries.joinToString { it.id }}",
            )
        val states = options.state?.let { listOf(it) } ?: entry.states
        val images = states.associateWith { state ->
            require(state in entry.states) {
                "Unknown state '$state' for '${entry.id}', expected ${entry.states.joinToString()}"
            }
            val file = options.output.resolve(entry.id).resolve("${slug(state)}.png")
            Files.createDirectories(file.parent)
            Files.write(file, renderEntry(entry, state, options))
            file
        }
        val contactSheet = captureContactSheet(registry, options)
        val index = writeIndex(repoRoot, registry, entry, options, images, contactSheet)
        return UiKitCaptureResult(images, contactSheet, index)
    }

    fun captureContactSheet(registry: UiKitRegistry, options: UiKitCaptureOptions): Path {
        val tiles = registry.entries
        val columns = KitMetrics.CaptureColumns
        val rows = ceil(tiles.size.toDouble() / columns.toDouble()).toInt()
        val width = columns * KitMetrics.CaptureTileWidth + (columns + 1) * TileGap
        val height = ContactHeader + rows * (KitMetrics.CaptureTileHeight + TileGap) + TileGap
        val png = renderScene(
            width = width,
            height = height,
            options = options,
        ) {
            ContactSheet(tiles)
        }
        val file = options.output.resolve("contact-sheet.png")
        Files.createDirectories(file.parent)
        Files.write(file, png)
        return file
    }

    fun renderEntry(entry: UiKitEntry, state: String, options: UiKitCaptureOptions): ByteArray =
        renderScene(width = options.width, height = entry.previewHeight, options = options) {
            val colors = HbTheme.colors
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.surface.canvas)
                    .padding(HbSpacing.L),
            ) {
                UiKitPreviewHost(entry = entry, state = state, params = entry.initialParams)
            }
        }

    private fun renderScene(
        width: Int,
        height: Int,
        options: UiKitCaptureOptions,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ): ByteArray {
        val scene = ImageComposeScene(width = width, height = height, density = Density(1f)) {
            CompositionLocalProvider(
                LocalLayoutDirection provides if (options.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                HbTheme(
                    appearance = options.appearance,
                    density = options.density,
                    motion = if (options.reducedMotion) HbMotionPreference.Reduced else HbMotionPreference.Full,
                    systemMotion = if (options.reducedMotion) {
                        HbMotionPreference.Reduced
                    } else {
                        HbMotionPreference.Full
                    },
                ) {
                    content()
                }
            }
        }
        try {
            scene.render(0L)
            scene.render(16_000_000L)
            val image = scene.render(600_000_000L)
            val data = image.encodeToData(EncodedImageFormat.PNG)
                ?: error("PNG encoding failed")
            return data.bytes
        } finally {
            scene.close()
        }
    }

    @androidx.compose.runtime.Composable
    private fun ContactSheet(entries: List<UiKitEntry>) {
        val colors = HbTheme.colors
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.surface.canvas)
                .padding(TileGap.dp),
            verticalArrangement = Arrangement.spacedBy(TileGap.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs)) {
                BasicText(
                    text = "Aurora UI kit — contact sheet",
                    style = HbTypography.PageTitle,
                    color = { colors.text.primary },
                )
                BasicText(
                    text = "${entries.size} элементов · разделы: " +
                        entries.groupingBy { it.section.title }.eachCount().entries.joinToString { "${it.key} (${it.value})" },
                    style = HbTypography.Metadata,
                    color = { colors.text.muted },
                )
            }
            entries.chunked(KitMetrics.CaptureColumns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(TileGap.dp)) {
                    row.forEach { entry ->
                        ContactTile(entry)
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun ContactTile(entry: UiKitEntry) {
        val colors = HbTheme.colors
        Column(
            modifier = Modifier
                .width(KitMetrics.CaptureTileWidth.dp)
                .height(KitMetrics.CaptureTileHeight.dp)
                .clip(HbShapes.Medium)
                .background(colors.surface.base)
                .padding(HbSpacing.S),
            verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = "${entry.section.title} / ${entry.title}",
                    style = HbTypography.Label,
                    color = { colors.text.primary },
                )
                BasicText(
                    text = entry.status.id,
                    style = HbTypography.Metadata,
                    color = { colors.text.muted },
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(HbShapes.Small)
                    .background(colors.surface.canvas)
                    .padding(HbSpacing.S),
            ) {
                UiKitPreviewHost(entry = entry, state = entry.defaultState, params = entry.initialParams)
            }
        }
    }

    private fun writeIndex(
        repoRoot: Path,
        registry: UiKitRegistry,
        entry: UiKitEntry,
        options: UiKitCaptureOptions,
        images: Map<String, Path>,
        contactSheet: Path,
    ): Path {
        val output = options.output
        val html = buildString {
            appendLine("<!doctype html>")
            appendLine("<html lang=\"ru\"><head><meta charset=\"utf-8\">")
            appendLine("<title>Aurora UI kit — ${escape(entry.title)}</title>")
            appendLine("<style>")
            appendLine("body{font:14px/1.5 system-ui,sans-serif;margin:24px;background:#111;color:#eee}")
            appendLine("h1{font-size:22px}h2{font-size:16px;margin-top:32px}")
            appendLine("img{max-width:100%;background:#222;border-radius:8px}")
            appendLine("table{border-collapse:collapse}td,th{padding:4px 12px;border-bottom:1px solid #333;text-align:left}")
            appendLine("code{background:#222;padding:1px 4px;border-radius:4px}")
            appendLine(".muted{color:#999} ul{max-width:900px}")
            appendLine("</style></head><body>")
            appendLine("<h1>${escape(entry.title)}</h1>")
            appendLine("<p><code>${escape(entry.route)}</code> · status <code>${entry.status.id}</code> · " +
                "source ${escape(entry.source.name)} · license ${escape(entry.source.license)} · " +
                "accessed ${entry.source.accessedAt}</p>")
            appendLine("<p class=\"muted\">Capture ${options.width}px · ${options.appearance} · " +
                "${options.density} · rtl=${options.rtl} · reducedMotion=${options.reducedMotion}</p>")
            appendLine("<p><a href=\"${escape(relative(output, contactSheet))}\">Полный контактный лист</a> · " +
                "<a href=\"${escape(relative(output, repoRoot.resolve("uikit_sandbox/docs/${entry.section.id}/${entry.id}.md")))}\">" +
                "docs-страница</a> · <a href=\"${escape(relative(output, repoRoot.resolve("uikit_sandbox/references/${entry.id}.md")))}\">" +
                "port brief</a></p>")
            appendLine("<h2>Состояния</h2>")
            images.forEach { (state, file) ->
                appendLine("<h3>${escape(state)}</h3>")
                appendLine("<img src=\"${escape(relative(output, file))}\" alt=\"${escape(entry.title)} — ${escape(state)}\">")
            }
            appendLine("<h2>Проверка перед интеграцией</h2>")
            appendLine("<ul>")
            appendLine("<li>Открыты docs и port brief; расхождения записаны в review.</li>")
            appendLine("<li>Проверены состояния: ${entry.states.joinToString { escape(it) }}.</li>")
            appendLine("<li>Проверены keyboard/a11y, motion, reduced motion и desktop-поведение.</li>")
            appendLine("<li>review-id: <code>${entry.id}</code>; production integration указывает " +
                "<code>// uikit-review: ${entry.id}</code>.</li>")
            appendLine("</ul>")
            appendLine("<h2>Registry</h2><table>")
            appendLine("<tr><th>id</th><td><code>${entry.id}</code></td></tr>")
            appendLine("<tr><th>section</th><td>${escape(entry.section.title)}</td></tr>")
            appendLine("<tr><th>tests</th><td>${entry.tests.joinToString { "<code>${escape(it)}</code>" }}</td></tr>")
            appendLine("</table>")
            appendLine("<p class=\"muted\">Реестр: ${escape(registry.updatedAt)} · ${registry.total} элементов.</p>")
            appendLine("</body></html>")
        }
        val file = output.resolve("index.html")
        Files.createDirectories(output)
        Files.writeString(file, html)
        return file
    }

    private fun relative(base: Path, target: Path): String =
        base.toAbsolutePath().normalize().relativize(target.toAbsolutePath().normalize())
            .toString().replace('\\', '/')

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun slug(value: String): String = value.lowercase().replace(Regex("[^a-z0-9-]+"), "-")

    private const val TileGap = 16
    private const val ContactHeader = 84
}
