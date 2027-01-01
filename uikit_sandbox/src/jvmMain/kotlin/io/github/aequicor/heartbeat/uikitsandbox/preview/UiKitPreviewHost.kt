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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbButton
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
import kotlinx.coroutines.flow.onStart
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import ru.aequicor.uikit.components.AuroraText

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
        // A scenario change resets just this example, including decisions and transient results.
        key(entry.id, state, params) {
            when (entry.id) {
                "tool-call-card" -> ToolCallPreview(state, params)
                "approval-card" -> ApprovalPreview(state, params)
                "context-meter" -> ContextMeterPreview(state, params)
                "command-palette" -> CommandPalettePreview(state, params)
                "row-settings" -> SettingsRowPreview(state, params)
                "row-list" -> ListRowPreview(state, params)
                "row-table" -> TableRowPreview()
                "row-tree" -> TreeRowPreview(state, params)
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
            .heightIn(min = entry.previewHeight.dp)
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
    var expanded by remember { mutableStateOf(params.toggle("expanded", true)) }
    var failed by remember { mutableStateOf(state == "error") }
    ToolCallCard(
        title = "Чтение файла",
        tool = tool,
        status = when {
            failed -> ToolCallStatus.Failed
            state == "loading" -> ToolCallStatus.Running
            else -> ToolCallStatus.Succeeded
        },
        target = target,
        details = when {
            failed || state == "empty" || state == "loading" -> null
            else -> "fun AuroraWorkTimeline(events: List<WorkEvent>) {\n    // …\n}"
        },
        metadata = when {
            state == "loading" -> null
            failed || state == "empty" -> "$duration ms"
            else -> "$duration ms · 3.1 KB"
        },
        expanded = expanded,
        onExpandedChange = { expanded = it },
        selected = state == "selected",
        enabled = state != "disabled",
        loading = state == "loading",
        errorMessage = if (failed) "Файл не найден: проверьте путь и права доступа" else null,
        emptyMessage = if (state == "empty") "Инструмент вернул пустой результат" else null,
        onRetry = { failed = false },
        interactionSource = source,
        focusRequester = focus,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ApprovalPreview(state: String, params: Map<String, UiKitParamValue>) {
    val source = rememberPreviewInteraction(state)
    val focus = rememberPreviewFocus(state)
    var decision by remember { mutableStateOf<String?>(null) }
    val empty = state == "empty"
    val risk = (params["risk"] as? UiKitParamValue.Choice)?.value
    ApprovalCard(
        title = "Запись в рабочую область",
        request = "skill-builder / workspace / rules.md",
        summary = if (empty) null else decision ?: "Агент хочет обновить правила эксперимента. " +
            "Файл будет перезаписан, старая версия останется в журнале.",
        risk = HbStatusTone.entries.firstOrNull { it.name.equals(risk, ignoreCase = true) } ?: HbStatusTone.Warning,
        details = if (empty) emptyList() else listOf(
            "Инструмент" to "write_file",
            "Изменение" to "+ 14 строк · − 2 строки",
            "Источник" to "@rules.md",
        ),
        approveLabel = params.text("approveLabel", "Разрешить"),
        rejectLabel = params.text("rejectLabel", "Отклонить"),
        onApprove = { decision = "В примере запись разрешена один раз. Файл не изменён." },
        onReject = { decision = "Запрос отклонён. Файл не изменён." },
        selected = state == "selected",
        enabled = state != "disabled" && !empty && decision == null,
        loading = state == "loading",
        errorMessage = if (state == "error" && decision == null) {
            "Не удалось отправить решение. Повторите попытку."
        } else null,
        emptyMessage = if (empty) "Детали запроса недоступны" else null,
        interactionSource = source,
        focusRequester = focus,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ContextMeterPreview(state: String, params: Map<String, UiKitParamValue>) {
    val source = rememberPreviewInteraction(state)
    val focus = rememberPreviewFocus(state)
    var selected by remember { mutableStateOf(state == "selected") }
    var failed by remember { mutableStateOf(state == "error") }
    ContextMeter(
        label = "Контекст запуска",
        usedTokens = if (state == "empty") 0 else 82_400,
        limitTokens = if (state == "empty") 0 else 128_000,
        warningFraction = params.number("warningFraction", 75) / 100f,
        criticalFraction = params.number("criticalFraction", 90) / 100f,
        caption = if (selected) "Свободно 45 600 токенов" else "Оценка по последнему запросу · сжатие включено",
        selected = selected,
        enabled = state != "disabled",
        loading = state == "loading",
        errorMessage = if (failed) "Не удалось получить размер контекста" else null,
        emptyMessage = if (state == "empty") "Контекст ещё не создан" else null,
        onClick = if (state == "loading" || state == "empty") null else {
            { if (failed) failed = false else selected = !selected }
        },
        interactionSource = source,
        focusRequester = focus,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CommandPalettePreview(state: String, params: Map<String, UiKitParamValue>) {
    val source = rememberPreviewInteraction(state)
    val focus = rememberPreviewFocus(state)
    val initialQuery = if (state == "empty") "zzz" else params.text("query", "rea")
    var query by remember { mutableStateOf(initialQuery) }
    var edited by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(if (state == "selected") 1 else params.number("selectedIndex", 0)) }
    var open by remember { mutableStateOf(true) }
    var chosen by remember { mutableStateOf<CommandPaletteItem?>(null) }
    if (!open) {
        Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.S)) {
            chosen?.let { HbText("Выбрана команда «${it.title}». Запуск в примере отключён.") }
            HbButton("Открыть палитру", onClick = { open = true })
        }
        return
    }
    // The initial snapshot is the catalog fixture. Subsequent queries search only local sample data.
    val items = when {
        !edited && state == "empty" -> emptyList()
        !edited -> sampleCommands
        else -> sampleCommands.filter { command ->
            listOfNotNull(command.title, command.subtitle, command.group, command.id)
                .any { it.contains(query.trim(), ignoreCase = true) }
        }
    }
    CommandPalette(
        query = query,
        onQueryChange = {
            query = it
            edited = true
            selected = 0
        },
        items = items.take(params.number("maxRows", 8).coerceAtLeast(0)),
        selectedIndex = selected,
        onSelectedIndexChange = { selected = it },
        onRun = {
            chosen = it
            open = false
        },
        onDismiss = {
            chosen = null
            open = false
        },
        loading = !edited && state == "loading",
        errorMessage = if (!edited && state == "error") "Индекс команд недоступен" else null,
        enabled = state != "disabled",
        interactionSource = source,
        focusRequester = focus,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SettingsRowPreview(state: String, params: Map<String, UiKitParamValue>) {
    val focus = rememberPreviewFocus(state)
    var checked by remember { mutableStateOf(true) }
    val enabled = state != "disabled" && params.toggle("enabled", true)
    HbSettingsRow(
        title = params.text("title", "Автозапуск"),
        description = "Запускать Heartbeat при входе в систему",
        enabled = enabled,
        control = { controlModifier ->
            HbSwitch(
                label = "",
                checked = checked,
                onCheckedChange = { checked = it },
                enabled = enabled,
                modifier = if (focus != null) controlModifier.focusRequester(focus) else controlModifier,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ListRowPreview(state: String, params: Map<String, UiKitParamValue>) {
    val colors = HbTheme.colors
    var description by remember { mutableStateOf("12 файлов · 2 изменены") }
    val enabled = state != "disabled" && params.toggle("enabled", true)
    HbListItem(
        onClick = { description = "Папка открыта" },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        trailing = {
            HbIconButton(
                contentDescription = "Свойства файла",
                onClick = { description = "Свойства · 12 файлов · 2 изменены" },
                enabled = enabled,
            ) {
                HbIcon(glyph = HbIconGlyph.More)
            }
        },
    ) {
        HbIcon(glyph = HbIconGlyph.FolderOpen, tint = HbTheme.colors.text.secondary)
        Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs)) {
            HbText(params.text("title", "components"), style = HbTypography.Label)
            AuroraText(
                text = description,
                style = HbTypography.Metadata,
                color = { colors.text.muted },
            )
        }
    }
}

@Composable
private fun TableRowPreview() {
    val rows = listOf(
        listOf("HbButton.kt", "Изменён", "12:41"),
        listOf("HbTable.kt", "Готов", "12:43"),
        listOf("AuroraWorkTimeline.kt", "Ошибка", "12:45"),
    )
    var selected by remember { mutableStateOf<Int?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.S)) {
        HbTable(
            columns = listOf("Файл", "Статус", "Время"),
            rows = rows,
            onRowClick = { selected = it },
        )
        selected?.let { HbText("Выбран файл ${rows[it].first()}") }
    }
}

@Composable
private fun TreeRowPreview(state: String, params: Map<String, UiKitParamValue>) {
    var expanded by remember { mutableStateOf(state == "expanded") }
    var selected by remember { mutableStateOf(state == "selected" || params.toggle("selected", false)) }
    val depth = params.number("depth", 0).coerceAtLeast(0)
    Column {
        HbTreeItem(
            label = "components",
            depth = depth,
            selected = selected,
            expanded = expanded,
            onExpandedChange = { expanded = it },
            onClick = { selected = !selected },
            modifier = Modifier.fillMaxWidth(),
        )
        if (expanded) HbTreeItem(label = "HbButton.kt", depth = depth + 1)
    }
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
        AuroraText(
            text = "Golos Text · Heartbeat Lab",
            style = HbTypography.PageTitle.copy(fontFamily = golos),
            color = { colors.text.primary },
        )
        AuroraText(
            text = "Интерфейс агентской студии: файлы, команды, инструменты.",
            style = HbTypography.Body.copy(fontFamily = golos),
            color = { colors.text.primary },
        )
        AuroraText(
            text = "0123456789 · 128 000 токенов · Æ æ Ë ë Ё ё",
            style = HbTypography.Metadata.copy(fontFamily = golos),
            color = { colors.text.secondary },
        )
    }
}

@Composable
private fun LogoPreview(state: String) {
    Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.S)) {
        // The wordmark has dark, fixed ink on transparent pixels. Keep the original brand colors.
        val colors = HbTheme.colors
        val paper = maxOf(colors.surface.base, colors.text.primary, compareBy { it.luminance() })
        Box(Modifier.background(paper, HbShapes.Small).padding(horizontal = HbSpacing.S)) {
            Image(
                painter = painterResource(Res.drawable.heartbeat_lab_logo),
                contentDescription = if (state == "disabled") null else "Heartbeat Lab",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .width(KitMetrics.LogoWidth)
                    .height(KitMetrics.LogoHeight),
            )
        }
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
    val measurer = rememberTextMeasurer()
    val code = HbTypography.Code
    val widest = rows.maxOf { (key, _) -> measurer.measure(key, style = code, softWrap = false).size.width }
    val keyWidth = maxOf(KitMetrics.KeyColumnWidth, with(LocalDensity.current) { widest.toDp() })
    Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs)) {
        rows.forEach { (key, value) ->
            Row(horizontalArrangement = Arrangement.spacedBy(HbSpacing.M)) {
                AuroraText(
                    text = key,
                    style = HbTypography.Code,
                    color = { colors.text.muted },
                    modifier = Modifier.width(keyWidth),
                )
                AuroraText(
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
    AuroraText(
        text = "Для элемента '$id' нет preview. Добавьте его в UiKitPreviewHost.kt.",
        style = HbTypography.Label,
        color = { colors.status.error.foreground },
    )
}

@Composable
private fun rememberPreviewInteraction(state: String): MutableInteractionSource = remember(state) {
    val source = MutableInteractionSource()
    if (state != "hover" && state != "press") return@remember source

    // Initial events emitted in a parent effect can be lost before the control subscribes.
    // Each collector starts with the requested held interaction, then receives real input.
    object : MutableInteractionSource by source {
        override val interactions = source.interactions.onStart {
            emit(HoverInteraction.Enter())
            if (state == "press") emit(PressInteraction.Press(Offset.Zero))
        }
    }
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
