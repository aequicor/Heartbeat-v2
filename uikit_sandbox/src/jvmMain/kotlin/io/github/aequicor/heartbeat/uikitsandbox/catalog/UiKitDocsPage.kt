package io.github.aequicor.heartbeat.uikitsandbox.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbChip
import io.github.aequicor.heartbeat.designsystem.components.HbDivider
import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.uikitsandbox.UiKitBootstrap
import io.github.aequicor.heartbeat.uikitsandbox.kit.KitMetrics
import io.github.aequicor.heartbeat.uikitsandbox.preview.UiKitPreviewFrame
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitEntry
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistry
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import ru.aequicor.uikit.components.AuroraText

/**
 * One docs page per kit element. The page is generated from the registry model, and the same model
 * feeds the Markdown pages; the live preview is the same composable as the capture.
 */
@Composable
fun UiKitDocsPage(
    entry: UiKitEntry?,
    registry: UiKitRegistry,
    bootstrap: UiKitBootstrap.Ready,
    previewState: String?,
    showDebug: Boolean,
    emptyReason: UiKitEmptyReason?,
    onPreviewState: (String) -> Unit,
    onBack: (() -> Unit)?,
    onOpenRoute: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entry == null) {
        EmptyDocs(reason = emptyReason, onOpenRoute = onOpenRoute, registry = registry, modifier = modifier)
        return
    }
    val colors = HbTheme.colors
    val state = previewState?.takeIf { it in entry.states } ?: entry.defaultState
    val params = if (entry.id == bootstrap.entry.id) bootstrap.params else entry.initialParams

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = KitMetrics.DocsBottomSpacing),
        verticalArrangement = Arrangement.spacedBy(HbSpacing.M),
    ) {
        if (onBack != null) {
            HbButton(
                text = "← Все элементы раздела",
                onClick = onBack,
                variant = HbButtonVariant.Ghost,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AuroraText(
                text = entry.title,
                style = HbTypography.PageTitle,
                color = { colors.text.primary },
                modifier = Modifier.weight(1f),
            )
            HbChip(label = entry.status.label, tone = entry.status.tone)
            HbChip(label = entry.section.title)
        }
        AuroraText(
            text = "${entry.route} · обновлено ${registry.updatedAt}",
            style = HbTypography.Metadata,
            color = { colors.text.muted },
        )
        AuroraText(
            text = entry.summary,
            style = HbTypography.Body,
            color = { colors.text.primary },
        )

        DocsBullets("Когда использовать", entry.whenToUse)
        DocsBullets("Когда не использовать", entry.whenNotToUse)

        DocsBlock("Анатомия и ключевые метрики") {
            AuroraText(
                text = "Анатомия",
                style = HbTypography.Label,
                color = { colors.text.primary },
            )
            DocsBullets(list = entry.anatomy)
            AuroraText(
                text = "Метрики",
                style = HbTypography.Label,
                color = { colors.text.primary },
            )
            DocsBullets(list = entry.metrics)
        }

        DocsBlock("Live preview") {
            UiKitPreviewFrame(
                entry = entry,
                state = state,
                params = params,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AuroraText(
                    text = "Состояние: $state",
                    style = HbTypography.Metadata,
                    color = { colors.text.muted },
                    modifier = Modifier.weight(1f),
                )
                HbButton(
                    text = "Скопировать команду capture",
                    onClick = { copyToClipboard("gradlew :uikit_sandbox:captureUiKit -Puikit.id=${entry.id}") },
                    variant = HbButtonVariant.Ghost,
                )
            }
        }

        DocsBlock("Варианты и состояния") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(HbSpacing.Xs),
                verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs),
            ) {
                entry.states.forEach { candidate ->
                    HbButton(
                        text = if (candidate == entry.defaultState) "$candidate · default" else candidate,
                        onClick = { onPreviewState(candidate) },
                        variant = if (candidate == state) {
                            HbButtonVariant.Secondary
                        } else {
                            HbButtonVariant.Ghost
                        },
                    )
                }
            }
        }

        DocsBlock("API / параметры") {
            entry.api.forEach { item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(HbShapes.Small)
                        .background(colors.surface.subtle)
                        .padding(HbSpacing.S),
                    verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs),
                ) {
                    AuroraText(
                        text = item.signature,
                        style = HbTypography.Code,
                        color = { colors.text.primary },
                    )
                    AuroraText(
                        text = item.description,
                        style = HbTypography.Detail,
                        color = { colors.text.secondary },
                    )
                }
            }
            AuroraText(
                text = "Начальные параметры",
                style = HbTypography.Label,
                color = { colors.text.primary },
            )
            entry.initialParams.forEach { (name, value) ->
                KeyValueRow(label = "$name · ${value.type}", value = value.display)
            }
        }

        DocsBlock("Примеры кода") {
            entry.examples.forEach { example ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AuroraText(
                        text = example.title,
                        style = HbTypography.Label,
                        color = { colors.text.primary },
                        modifier = Modifier.weight(1f),
                    )
                    HbButton(
                        text = "Копировать",
                        onClick = { copyToClipboard(example.code) },
                        variant = HbButtonVariant.Ghost,
                    )
                }
                CodeBlock(example.code)
            }
        }

        DocsBlock("Клавиатура и accessibility") {
            DocsBullets(title = "Клавиатура", list = entry.keyboard)
            DocsBullets(title = "Accessibility", list = entry.accessibility)
        }

        DocsBullets("Motion", entry.motion)
        DocsBullets("Desktop-особенности", entry.desktop)

        DocsBlock("Источник, лицензия и статус") {
            KeyValueRow("id", entry.id)
            KeyValueRow("section", entry.section.id)
            KeyValueRow("status", entry.status.id)
            KeyValueRow("source", entry.source.name)
            KeyValueRow("url", entry.source.url)
            KeyValueRow("license", entry.source.license)
            KeyValueRow("accessed_at", entry.source.accessedAt)
            KeyValueRow("reference", "uikit_sandbox/references/${entry.id}.md")
            Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs)) {
                AuroraText(
                    text = "files",
                    style = HbTypography.Metadata,
                    color = { colors.text.muted },
                )
                entry.files.forEach { file ->
                    AuroraText(
                        text = file,
                        style = HbTypography.Code,
                        color = { colors.text.secondary },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                AuroraText(
                    text = "tests",
                    style = HbTypography.Metadata,
                    color = { colors.text.muted },
                )
                entry.tests.forEach { file ->
                    AuroraText(
                        text = file,
                        style = HbTypography.Code,
                        color = { colors.text.secondary },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        DocsBullets("Известные отклонения", entry.deviations)

        DocsBlock("Changelog") {
            entry.changelog.forEach { change ->
                Row(horizontalArrangement = Arrangement.spacedBy(HbSpacing.M)) {
                    AuroraText(
                        text = change.date,
                        style = HbTypography.Metadata,
                        color = { colors.text.muted },
                        modifier = Modifier.width(KitMetrics.KeyColumnWidth),
                    )
                    AuroraText(
                        text = change.note,
                        style = HbTypography.Detail,
                        color = { colors.text.secondary },
                        modifier = Modifier.weight(1f),
                    )
                }
                HbDivider()
            }
        }

        if (showDebug) {
            UiKitDebugPanel(bootstrap = bootstrap)
        }
    }
}

@Composable
private fun EmptyDocs(
    reason: UiKitEmptyReason?,
    onOpenRoute: (String) -> Unit,
    registry: UiKitRegistry,
    modifier: Modifier = Modifier,
) {
    val colors = HbTheme.colors
    val (title, hint) = when (reason) {
        UiKitEmptyReason.NoSearchResults -> "Поиск ничего не нашёл" to
            "Измените запрос. Каталог не открывает первый элемент вместо найденного."

        UiKitEmptyReason.NoCategoryResults -> "В категории нет элементов" to
            "Сбросьте категорию или выберите другую."

        UiKitEmptyReason.EmptySection, null -> "В разделе пока нет элементов" to
            "Добавьте элемент через scaffoldUiKit; docs-страница появится после registry-entry."
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(HbSpacing.L),
        verticalArrangement = Arrangement.spacedBy(HbSpacing.S),
    ) {
        HbChip(label = "Нет выбранного элемента", tone = HbStatusTone.Warning)
        AuroraText(
            text = title,
            style = HbTypography.Title,
            color = { colors.text.primary },
        )
        AuroraText(
            text = hint,
            style = HbTypography.Detail,
            color = { colors.text.secondary },
        )
        if (registry.entries.isNotEmpty()) {
            HbButton(
                text = "Открыть ${registry.entries.first().route}",
                onClick = { onOpenRoute(registry.entries.first().route) },
                variant = HbButtonVariant.Secondary,
            )
        }
    }
}

@Composable
private fun DocsBlock(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HbTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = KitMetrics.DocsMaxWidth),
        verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs),
    ) {
        AuroraText(
            text = title,
            style = HbTypography.Title,
            color = { colors.text.primary },
        )
        content()
    }
}

@Composable
private fun DocsBullets(
    title: String? = null,
    list: List<String>,
) {
    val colors = HbTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs)) {
        if (title != null) {
            AuroraText(
                text = title,
                style = HbTypography.Title,
                color = { colors.text.primary },
            )
        }
        list.forEach { item ->
            Row(horizontalArrangement = Arrangement.spacedBy(HbSpacing.Xs)) {
                AuroraText(
                    text = "•",
                    style = HbTypography.Detail,
                    color = { colors.text.muted },
                )
                AuroraText(
                    text = item,
                    style = HbTypography.Detail,
                    color = { colors.text.secondary },
                )
            }
        }
    }
}

@Composable
private fun KeyValueRow(label: String, value: String) {
    val colors = HbTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HbSpacing.M),
        verticalAlignment = Alignment.Top,
    ) {
        AuroraText(
            text = label,
            style = HbTypography.Metadata,
            color = { colors.text.muted },
            modifier = Modifier.width(KitMetrics.DebugLabelWidth),
        )
        AuroraText(
            text = value,
            style = HbTypography.Detail,
            color = { colors.text.primary },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CodeBlock(code: String) {
    val colors = HbTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = KitMetrics.CodeBlockMaxHeight)
            .clip(HbShapes.Small)
            .background(colors.surface.subtle)
            .horizontalScroll(rememberScrollState())
            .verticalScroll(rememberScrollState())
            .padding(HbSpacing.S),
    ) {
        AuroraText(
            text = code,
            style = HbTypography.Code,
            color = { colors.text.primary },
        )
    }
}

private fun copyToClipboard(text: String) {
    runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }
}
