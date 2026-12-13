package io.github.aequicor.heartbeat.uikitsandbox.preview

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import io.github.aequicor.heartbeat.designsystem.components.HbChip
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbIconButton
import io.github.aequicor.heartbeat.designsystem.components.HbListItem
import io.github.aequicor.heartbeat.designsystem.components.HbSettingsRow
import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.designsystem.components.HbSwitch
import io.github.aequicor.heartbeat.designsystem.components.HbTable
import io.github.aequicor.heartbeat.designsystem.components.HbText
import io.github.aequicor.heartbeat.designsystem.components.HbTreeItem
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.resources.Res
import io.github.aequicor.heartbeat.designsystem.resources.golos_text
import io.github.aequicor.heartbeat.designsystem.resources.hb_busy
import io.github.aequicor.heartbeat.designsystem.resources.hb_collapse
import io.github.aequicor.heartbeat.designsystem.resources.hb_expand
import io.github.aequicor.heartbeat.designsystem.resources.hb_no_options
import io.github.aequicor.heartbeat.designsystem.resources.heartbeat_lab_logo
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.uikitsandbox.kit.ApprovalCard
import io.github.aequicor.heartbeat.uikitsandbox.kit.ApprovalSealIllustration
import io.github.aequicor.heartbeat.uikitsandbox.kit.CommandPalette
import io.github.aequicor.heartbeat.uikitsandbox.kit.CommandPaletteItem
import io.github.aequicor.heartbeat.uikitsandbox.kit.ContextMeter
import io.github.aequicor.heartbeat.uikitsandbox.kit.EmptyWorkspaceIllustration
import io.github.aequicor.heartbeat.uikitsandbox.kit.KitMetrics
import io.github.aequicor.heartbeat.uikitsandbox.kit.ToolCallCard
import io.github.aequicor.heartbeat.uikitsandbox.kit.ToolCallStatus
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitParamValue
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitEntry
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Renders one registry element in one state. The docs page, the selected-element capture and the
 * contact sheet all call this function, so a preview cannot exist in one surface and be missing in
 * another.
 */
@Composable
fun UiKitPreviewHost(
    entry: UiKitEntry,
    state: String,
    params: Map<String, UiKitParamValue>,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        when (entry.id) {
            "tool-call-card" -> ToolCallPreview(state, params)
            "approval-card" -> ApprovalPreview(state)
            "context-meter" -> ContextMeterPreview(state)
            "command-palette" -> CommandPalettePreview(state)
            "row-settings" -> SettingsRowPreview(state)
            "row-list" -> ListRowPreview(state)
            "row-table" -> TableRowPreview()
            "row-tree" -> TreeRowPreview(state)
            "icon-search" -> IconPreview(HbIconGlyph.Search, state)
            "icon-terminal" -> IconPreview(HbIconGlyph.Terminal, state)
            "icon-shield" -> IconPreview(HbIconGlyph.ShieldAlert, state)
            "illustration-empty-workspace" -> EmptyWorkspaceIllustration()
            "illustration-approval-seal" -> ApprovalSealIllustration()
            "resource-golos-text" -> GolosPreview()
            "resource-heartbeat-logo" -> LogoPreview(state)
            "resource-string-bundle" -> StringBundlePreview()
            else -> MissingPreview(entry.id)
        }
    }
}

/** Canvas of a preview: the docs page and the capture share the same frame. */
@Composable
fun UiKitPreviewFrame(
    entry: UiKitEntry,
    state: String,
    params: Map<String, UiKitParamValue>,
    modifier: Modifier = Modifier,
) {
    val colors = HbTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface.canvas, HbShapes.Medium)
            .padding(HbSpacing.L),
        contentAlignment = Alignment.TopStart,
    ) {
        UiKitPreviewHost(entry = entry, state = state, params = params)
    }
}

@Composable
private fun ToolCallPreview(state: String, params: Map<String, UiKitParamValue>) {
    val source = rememberPreviewInteraction(state)
    val focus = rememberPreviewFocus(state)
    val tool = params.text("tool", "read_file")
    val target = params.text("target", "src/main/kotlin/…/AuroraWorkTimeline.kt")
    val duration = params.number("duration", 420)
    ToolCallCard(
        title = "Чтение файла",
        tool = tool,
        status = if (state == "error") ToolCallStatus.Failed else ToolCallStatus.Succeeded,
        target = target,
        details = when (state) {
            "empty" -> null
            else -> "fun AuroraWorkTimeline(events: List<WorkEvent>) {\n    // …\n}"
        },
        metadata = "$duration ms · 3.1 KB",
        expanded = params.toggle("expanded", true),
        onExpandedChange = {},
        selected = state == "selected",
        enabled = state != "disabled",
        loading = state == "loading",
        errorMessage = if (state == "error") "Файл не найден: проверьте путь и права доступа" else null,
        emptyMessage = if (state == "empty") "Инструмент вернул пустой результат" else null,
        onRetry = if (state == "error") ({}) else null,
        interactionSource = source,
        focusRequester = focus,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ApprovalPreview(state: String) {
    val source = rememberPreviewInteraction(state)
    val focus = rememberPreviewFocus(state)
    ApprovalCard(
        title = "Запись в рабочую область",
        request = "skill-builder / workspace / rules.md",
        summary = "Агент хочет обновить правила эксперимента. Файл будет перезаписан, старая версия останется в журнале.",
        risk = HbStatusTone.Warning,
        details = listOf(
            "Инструмент" to "write_file",
            "Изменение" to "+ 14 строк · − 2 строки",
            "Источник" to "@rules.md",
        ),
        onApprove = {},
        onReject = {},
        selected = state == "selected",
        enabled = state != "disabled",
        loading = state == "loading",
        errorMessage = if (state == "error") "Не удалось отправить решение. Повторите попытку." else null,
        emptyMessage = if (state == "empty") "Детали запроса недоступны" else null,
        interactionSource = source,
        focusRequester = focus,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ContextMeterPreview(state: String) {
    val source = rememberPreviewInteraction(state)
    val focus = rememberPreviewFocus(state)
    ContextMeter(
        label = "Контекст запуска",
        usedTokens = if (state == "empty") 0 else 82_400,
        limitTokens = if (state == "empty") 0 else 128_000,
        caption = "Оценка по последнему запросу · сжатие включено",
        selected = state == "selected",
        enabled = state != "disabled",
        loading = state == "loading",
        errorMessage = if (state == "error") "Не удалось получить размер контекста" else null,
        emptyMessage = if (state == "empty") "Контекст ещё не создан" else null,
        onClick = {},
        interactionSource = source,
        focusRequester = focus,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CommandPalettePreview(state: String) {
    val source = rememberPreviewInteraction(state)
    val focus = rememberPreviewFocus(state)
    val items = if (state == "empty") emptyList() else sampleCommands
    CommandPalette(
        query = if (state == "empty") "zzz" else "rea",
        onQueryChange = {},
        items = items,
        selectedIndex = if (state == "selected") 1 else 0,
        onRun = {},
        onDismiss = {},
        loading = state == "loading",
        errorMessage = if (state == "error") "Индекс команд недоступен" else null,
        enabled = state != "disabled",
        interactionSource = source,
        focusRequester = focus,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SettingsRowPreview(state: String) {
    val focus = rememberPreviewFocus(state)
    HbSettingsRow(
        title = "Автозапуск",
        description = "Запускать Heartbeat при входе в систему",
        enabled = state != "disabled",
        control = { controlModifier ->
            HbSwitch(
                label = "",
                checked = true,
                onCheckedChange = {},
                enabled = state != "disabled",
                modifier = if (focus != null) controlModifier.focusRequester(focus) else controlModifier,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ListRowPreview(state: String) {
    val colors = HbTheme.colors
    HbListItem(
        onClick = {},
        enabled = state != "disabled",
        modifier = Modifier.fillMaxWidth(),
        trailing = {
            HbIconButton(
                contentDescription = "Свойства файла",
                onClick = {},
                enabled = state != "disabled",
            ) {
                HbIcon(glyph = HbIconGlyph.More)
            }
        },
    ) {
        HbIcon(glyph = HbIconGlyph.FolderOpen, tint = HbTheme.colors.text.secondary)
        Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs)) {
            HbText("components", style = HbTypography.Label)
            BasicText(
                text = "12 файлов · 2 изменены",
                style = HbTypography.Metadata,
                color = { colors.text.muted },
            )
        }
    }
}

@Composable
private fun TableRowPreview() {
    HbTable(
        columns = listOf("Файл", "Статус", "Время"),
        rows = listOf(
            listOf("HbButton.kt", "Изменён", "12:41"),
            listOf("HbTable.kt", "Готов", "12:43"),
            listOf("AuroraWorkTimeline.kt", "Ошибка", "12:45"),
        ),
        onRowClick = {},
    )
}

@Composable
private fun TreeRowPreview(state: String) {
    HbTreeItem(
        label = "components",
        depth = 0,
        selected = state == "selected",
        expanded = state == "expanded",
        onExpandedChange = if (state == "expanded") ({ _: Boolean -> }) else null,
        onClick = {},
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun IconPreview(glyph: HbIconGlyph, state: String) {
    val colors = HbTheme.colors
    val tint = when (state) {
        "muted" -> colors.text.muted
        "disabled" -> colors.text.disabled
        "selected" -> colors.selection.indicator
        else -> colors.text.primary
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(HbSpacing.L),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(colors.surface.base, HbShapes.Medium)
            .padding(HbSpacing.M),
    ) {
        HbIcon(glyph = glyph, size = KitMetrics.IconSmall, tint = tint)
        HbIcon(glyph = glyph, size = KitMetrics.IconMedium, tint = tint)
        HbIcon(glyph = glyph, size = KitMetrics.IconLarge, tint = tint)
        if (state == "selected") {
            HbChip(label = "Выбран", selected = true)
        }
    }
}

@Composable
private fun GolosPreview() {
    val colors = HbTheme.colors
    val golos = FontFamily(Font(Res.font.golos_text))
    Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.S)) {
        BasicText(
            text = "Golos Text · Heartbeat Lab",
            style = HbTypography.PageTitle.copy(fontFamily = golos),
            color = { colors.text.primary },
        )
        BasicText(
            text = "Интерфейс агентской студии: файлы, команды, инструменты.",
            style = HbTypography.Body.copy(fontFamily = golos),
            color = { colors.text.primary },
        )
        BasicText(
            text = "0123456789 · 128 000 токенов · Æ æ Ë ë Ё ё",
            style = HbTypography.Metadata.copy(fontFamily = golos),
            color = { colors.text.secondary },
        )
    }
}

@Composable
private fun LogoPreview(state: String) {
    Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.S)) {
        Image(
            painter = painterResource(Res.drawable.heartbeat_lab_logo),
            contentDescription = if (state == "disabled") null else "Heartbeat Lab",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .width(KitMetrics.LogoWidth)
                .height(KitMetrics.LogoHeight),
        )
        HbChip(label = "heartbeat_lab_logo.png", tone = HbStatusTone.Neutral)
    }
}

@Composable
private fun StringBundlePreview() {
    val colors = HbTheme.colors
    val rows = listOf(
        "hb_busy" to stringResource(Res.string.hb_busy),
        "hb_expand" to stringResource(Res.string.hb_expand),
        "hb_collapse" to stringResource(Res.string.hb_collapse),
        "hb_no_options" to stringResource(Res.string.hb_no_options),
    )
    Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs)) {
        rows.forEach { (key, value) ->
            Row(horizontalArrangement = Arrangement.spacedBy(HbSpacing.M)) {
                BasicText(
                    text = key,
                    style = HbTypography.Code,
                    color = { colors.text.muted },
                    modifier = Modifier.width(KitMetrics.KeyColumnWidth),
                )
                BasicText(
                    text = value,
                    style = HbTypography.Label,
                    color = { colors.text.primary },
                )
            }
        }
    }
}

@Composable
private fun MissingPreview(id: String) {
    val colors = HbTheme.colors
    BasicText(
        text = "Для элемента '$id' нет preview. Добавьте его в UiKitPreviewHost.kt.",
        style = HbTypography.Label,
        color = { colors.status.error.foreground },
    )
}

@Composable
private fun rememberPreviewInteraction(state: String): MutableInteractionSource {
    val source = remember(state) { MutableInteractionSource() }
    LaunchedEffect(state) {
        when (state) {
            "hover" -> source.emit(HoverInteraction.Enter())
            "press" -> source.emit(PressInteraction.Press(Offset.Zero))
        }
    }
    return source
}

@Composable
private fun rememberPreviewFocus(state: String): FocusRequester? {
    val requester = remember { FocusRequester() }
    LaunchedEffect(state) {
        if (state == "focus") {
            withFrameNanos { }
            runCatching { requester.requestFocus() }
        }
    }
    return requester.takeIf { state == "focus" }
}

private fun Map<String, UiKitParamValue>.text(name: String, fallback: String): String =
    (this[name] as? UiKitParamValue.Text)?.value ?: fallback

private fun Map<String, UiKitParamValue>.number(name: String, fallback: Int): Int =
    (this[name] as? UiKitParamValue.Number)?.value ?: fallback

private fun Map<String, UiKitParamValue>.toggle(name: String, fallback: Boolean): Boolean =
    (this[name] as? UiKitParamValue.Toggle)?.value ?: fallback

private val sampleCommands = listOf(
    CommandPaletteItem(
        id = "read-file",
        title = "Прочитать файл",
        subtitle = "read_file · AuroraWorkTimeline.kt",
        shortcut = listOf("⌘", "O"),
        group = "Инструменты",
    ),
    CommandPaletteItem(
        id = "run-tests",
        title = "Запустить тесты",
        subtitle = "gradlew :uikit_sandbox:jvmTest",
        shortcut = listOf("⌘", "T"),
        group = "Команды",
    ),
    CommandPaletteItem(
        id = "attach-file",
        title = "Прикрепить файл",
        subtitle = "@/docs/specs/architecture.md",
        group = "Контекст",
    ),
)
