package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.navigation.compose.LocalExternalFileOpener
import kotlinx.coroutines.launch
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

// A project-scoped file resolver follows the same composition as the platform's URI handler,
// including nested preview dialogs. Never default to the process's working directory.
@Suppress("CompositionLocalAllowlist")
private val LocalMarkdownMedia = staticCompositionLocalOf<MarkdownMedia?> { null }

private class ReportSource(
    val selection: SkillState.ReportImages?,
    val snapshot: ExecutionSnapshot?,
    val editable: Boolean,
    val request: (SkillAction) -> Unit,
)

@Suppress("CompositionLocalAllowlist")
private val LocalReportSource = staticCompositionLocalOf<ReportSource?> { null }

@Composable
internal fun MarkdownScope(
    media: MarkdownMedia,
    state: SkillState,
    onAction: (SkillAction) -> Unit,
    content: @Composable () -> Unit,
) {
    val editable = state.busy == null && !state.blocked && state.run?.inputs?.sameInputs(state.current) == true
    val source = remember(state.reportImages, state.run, editable, onAction) {
        ReportSource(state.reportImages, state.run, editable, onAction)
    }
    CompositionLocalProvider(LocalMarkdownMedia provides media, LocalReportSource provides source, content = content)
}

@Composable
internal fun ReportMarkdown(
    result: ExecutionResult,
    blocks: List<MarkdownBlock>,
    assessment: @Composable () -> Unit,
) {
    val authoringInk = Tokens.current
    val execution = result.id
    val source = LocalReportSource.current
    val media = LocalMarkdownMedia.current
    val selection = if (result.assessmentReady) {
        SkillState.ReportImages(execution, result.pendingImages)
    } else source?.selection?.takeIf { it.execution == execution }
    val loading = source != null && selection == null && result.reportMarkdown.isNotBlank()
    if (source != null && loading) {
        SideEffect(execution) { source.request(SkillAction.LoadReportImages(execution)) }
        SkillText("Загрузка отчёта…", color = authoringInk.FieldMuted, size = 13)
    }
    val saved = selection?.images.orEmpty()
    val resolver = remember(execution, saved, media) { media?.forReport(saved) }
    val pictures = remember(saved, blocks) {
        val inline = blocks.filterIsInstance<MarkdownBlock.Picture>().associateBy { it.source }
        saved.filterValues { it.isNotBlank() }.entries.distinctBy { it.value }.map { (name, _) ->
            inline[name] ?: MarkdownBlock.Picture(result.pendingCaptions[name] ?: "Снимок исполнения", name)
        }
    }
    if (selection != null && media != null) {
        ReportPictures(pictures, resolver)
        ReportIllustrations(
            selection, media, source?.editable == true && result.restored && result.reportMarkdown.isNotBlank(),
            { source?.request?.invoke(it) },
        )
    }
    assessment()
    if (loading) return
    val snapshot = source?.snapshot
    if (snapshot != null) ReportCriterionChart(snapshot, result)
    ReportBody(blocks, saved, pictures, resolver)
}

@Composable
internal fun SkillMarkdown(value: String, modifier: Modifier = Modifier) {
    val colors = ru.aequicor.uikit.workspace.AuthoringLayout.current
    val blocks = remember(value, colors) { parseMarkdown(value, colors) }
    MarkdownBody(blocks, modifier)
}

@Composable
internal fun MarkdownBody(blocks: List<MarkdownBlock>, modifier: Modifier = Modifier) {
    val web = LocalUriHandler.current
    val media = LocalMarkdownMedia.current
    val opener = LocalExternalFileOpener.current
    val scope = rememberCoroutineScope()
    var failed by remember(media, blocks) { mutableStateOf(false) }
    var preview by remember(media, blocks) { mutableStateOf<ImageBitmap?>(null) }
    val links = remember(media, web, opener, scope, blocks) {
        object : UriHandler {
            override fun openUri(uri: String) {
                failed = false
                val url = MarkdownMedia.web(uri)?.takeUnless { media?.isSaved(uri) == true }
                if (url == null) {
                    scope.launch {
                        if (media?.isPicture(uri) == true) {
                            preview = media.image(uri)
                            failed = preview == null
                        } else {
                            val file = media?.externalFile(uri)
                            failed = file == null || opener?.open(file)?.isSuccess != true
                        }
                    }
                } else {
                    try {
                        web.openUri(url)
                    } catch (_: IllegalArgumentException) {
                        failed = true
                    } catch (_: IllegalStateException) {
                        failed = true
                    }
                }
            }
        }
    }
    CompositionLocalProvider(LocalUriHandler provides links) {
        MarkdownContent(blocks, modifier)
    }
    val image = preview
    if (image != null) {
        DisableSelection { PictureViewer("Изображение", image) { preview = null } }
    }
    if (failed) {
        DisableSelection {
            SkillDialog("Не удалось открыть ссылку", { failed = false }) {
                SkillText("Проверьте адрес и доступ к файлу.")
                SkillButton("Закрыть", { failed = false })
            }
        }
    }
}

@Composable
internal fun MarkdownContent(
    blocks: List<MarkdownBlock>,
    modifier: Modifier = Modifier,
    header: Boolean = false,
) {
    val authoringInk = Tokens.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Code -> SkillCode(block.text)
                is MarkdownBlock.Picture -> MarkdownPicture(block, LocalMarkdownMedia.current)
                is MarkdownBlock.Table -> MarkdownTable(block)
                is MarkdownBlock.Text -> AuroraText(
                    text = block.text,
                    modifier = if (block.heading) Modifier.semantics { heading() } else Modifier,
                    style = HbTypography.Body.copy(
                        color = authoringInk.Ink, fontSize = Tokens.BodySize, lineHeight = Tokens.BodyLineHeight,
                        fontWeight = if (header || block.heading) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ReportPictures(pictures: List<MarkdownBlock.Picture>, resolver: MarkdownMedia?) {
    val authoringInk = Tokens.current
    if (pictures.isNotEmpty()) {
        SkillText("Снимки исполнения · ${pictures.size}", bold = true)
        pictures.forEach { picture ->
            SkillText(picture.label, size = 13, color = authoringInk.HeaderMuted)
            MarkdownPicture(picture.copy(link = null), resolver)
        }
    }
}

@Composable
private fun ReportBody(
    blocks: List<MarkdownBlock>,
    saved: Map<String, String>,
    pictures: List<MarkdownBlock.Picture>,
    resolver: MarkdownMedia?,
) {
    if (blocks.isNotEmpty()) {
        val text = blocks.filterNot {
            it is MarkdownBlock.Picture && !saved[it.source].isNullOrBlank() ||
                it is MarkdownBlock.Text && it.heading && it.text.text == "Снимки проверок" && pictures.isNotEmpty()
        }
        if (text.isNotEmpty()) {
            SkillText("Отчёт оценщика", Modifier.semantics { heading() }, bold = true)
            CompositionLocalProvider(LocalMarkdownMedia provides resolver) { MarkdownBody(text) }
        }
    }
}

@Composable
internal fun ArticleEvidence(result: ExecutionResult, firstFigure: Int) {
    val source = LocalReportSource.current
    val media = LocalMarkdownMedia.current
    val saved = source?.selection?.takeIf { it.execution == result.id }?.images
    val needImages = result.reportMarkdown.isNotBlank() && !result.assessmentReady
    if (source != null && saved == null && needImages) {
        SideEffect(result.id) { source.request(SkillAction.LoadReportImages(result.id)) }
    }
    val images = if (result.assessmentReady) result.pendingImages else saved.orEmpty()
    val resolver = remember(result.id, media, images) { media?.forReport(images) }
    val colors = ru.aequicor.uikit.workspace.AuthoringLayout.current
    val blocks = remember(result.reportMarkdown, colors) { parseMarkdown(result.reportMarkdown, colors) }
    ArticleBlocks(blocks)
    images.filterValues { it.isNotBlank() }.entries.distinctBy { it.value }.forEachIndexed { index, (path, _) ->
        val caption = blocks.filterIsInstance<MarkdownBlock.Picture>().firstOrNull { it.source == path }?.label
            ?: result.pendingCaptions[path] ?: path
        val bitmap by produceState<ImageBitmap?>(null, resolver, path) { value = resolver?.image(path) }
        bitmap?.let { Image(it, caption, Modifier.fillMaxWidth()) }
        FigureCaption(firstFigure + index, caption)
    }
}

@Composable
private fun ArticleBlocks(blocks: List<MarkdownBlock>) {
    blocks.forEach { block ->
        when (block) {
            is MarkdownBlock.Text -> SkillText(block.text.text, bold = block.heading,
                size = if (block.heading) 19 else 16)
            is MarkdownBlock.Code -> SkillCode(block.text)
            is MarkdownBlock.Table -> block.rows.forEach { row ->
                val text = row.flatten().filterIsInstance<MarkdownBlock.Text>().joinToString(" · ") { it.text.text }
                if (text.isNotBlank()) SkillText(text, size = 16)
            }
            is MarkdownBlock.Picture -> Unit
        }
    }
}
