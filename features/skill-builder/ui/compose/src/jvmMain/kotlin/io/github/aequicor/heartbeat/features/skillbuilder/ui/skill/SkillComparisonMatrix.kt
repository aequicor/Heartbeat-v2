package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionVersion
import java.util.Locale
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as SkillTokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

internal val ExecutionVersion.title: String
    get() {
        val name = hypothesis?.name ?: "Исходное окружение"
        val revision = number ?: hypothesis?.version?.takeIf { it > 1 }
        return if (revision == null) name else "Версия $revision · $name"
    }

@Composable
internal fun SkillMatrix(
    snapshot: ExecutionSnapshot,
    selected: ExecutionVersion,
    repeat: Int,
    onSelect: (ExecutionVersion, Int) -> Unit,
) {
    val authoringInk = SkillTokens.current
    val environments = remember(snapshot) { snapshot.repeatColumns() }
    if (environments.isEmpty()) return
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val theme = HbTypography.Label
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val grid = remember(snapshot, maxWidth, density, measurer, theme) {
            MatrixGeometry(snapshot, environments.size, maxWidth, density, measurer, theme)
        }
        val viewport = minOf(maxWidth - grid.criteriaWidth, grid.valueWidth * environments.size)
        LaunchedEffect(selected.key, repeat, grid.valueWidth, viewport) {
            val index = environments.indexOfFirst { it.first.key == selected.key && it.second == repeat }
            val width = with(density) { grid.valueWidth.roundToPx() }
            val start = index * width
            val end = start + width - with(density) { viewport.roundToPx() }
            if (start < scroll.value) scroll.scrollTo(start)
            else if (end > scroll.value) scroll.scrollTo(end)
        }
        Row(Modifier.width(grid.criteriaWidth + viewport).semantics {
            collectionInfo = CollectionInfo(grid.labels.size + 1, environments.size + 1)
        }) {
            SkillCriteriaColumn(grid)
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
                    snapshot.versions.forEach { version ->
                        val count = maxOf(version.planned, version.results.size)
                        val first = environments.indexOfFirst { it.first.key == version.key }
                        Column {
                            val name = version.hypothesis?.let { "${it.name} · v${version.number ?: it.version}" }
                                ?: version.title
                            Box(Modifier.width(grid.valueWidth * count).height(grid.groupHeight)
                                .background(authoringInk.ControlSurface), contentAlignment = Alignment.Center) {
                                CellText(name, label = false, header = true)
                            }
                            Row {
                                repeat(count) { index ->
                                    val number = index + 1
                                    val chosen = selected.key == version.key && number == repeat
                                    SkillEnvironmentColumn(snapshot, version, number, first + number, chosen, grid) {
                                        onSelect(version, number)
                                    }
                                }
                            }
                        }
                    }
                }
                if (scroll.maxValue in 1 until Int.MAX_VALUE) {
                    HorizontalScrollbar(rememberScrollbarAdapter(scroll), Modifier.fillMaxWidth())
                }
            }
        }
    }
}

// All columns share one measurement so the horizontal scroll pane and the pinned labels stay aligned.
private class MatrixGeometry(
    snapshot: ExecutionSnapshot,
    columns: Int,
    width: Dp,
    val density: Density,
    measurer: TextMeasurer,
    theme: TextStyle,
) {

    private val scale = density.fontScale.coerceAtLeast(1f)
    private val labelStyle = matrixTextStyle(theme)
    private val minHeight = SkillTokens.MatrixRowHeight * scale
    private val summaryHeight = SkillTokens.MatrixSummaryHeight * scale
    private val minimumCriteria = minOf(
        width / 2, SkillTokens.MatrixCriteriaWidth * scale,
        (width - SkillTokens.MatrixEnvironmentMinWidth * columns).coerceAtLeast(width / 3),
    )
    private val maximumWidth = if (snapshot.inputs.hasThroughHypotheses) {
        SkillTokens.MatrixEnvironmentMinWidth * 2
    } else SkillTokens.MatrixEnvironmentMaxWidth
    val valueWidth = ((width - minimumCriteria) / columns)
        .coerceIn(SkillTokens.MatrixEnvironmentMinWidth, maximumWidth)
    val criteriaWidth = with(density) {
        // The column widths round separately on fractional desktop scales.
        val remaining = width.roundToPx() - valueWidth.roundToPx() * columns
        remaining.toDp().coerceIn(minimumCriteria, SkillTokens.MatrixCriteriaWidth * 1.7f * scale)
    }
    val groupHeight = with(density) {
        maxOf(summaryHeight, SkillTokens.ComparisonDetailLine.toDp() * HeaderLines + Layout.ControlGap * 2)
    }
    val headerHeight = minHeight
    val labels = buildList<Pair<String, String?>> {
        snapshot.criteria.forEachIndexed { index, criterion -> add("${index + 1}. $criterion" to null) }
        add("Допуск" to null)
        add("Итог" to "С частичным зачётом")
        if (!snapshot.inputs.skipBaseline) add("Прирост к исходной оценке" to "В процентных пунктах")
        if (snapshot.inputs.hasThroughHypotheses) add("К предыдущей версии" to "В процентных пунктах")
    }
    val rowHeights = labels.map { (title, note) ->
        val height = if (note == null) textHeight(measurer, title, labelStyle)
        else textHeight(measurer, title, matrixTextStyle(theme, emphasis = true)) +
            textHeight(measurer, note, labelStyle)
        val minimum = if (note == null) minHeight else summaryHeight
        (height + Layout.ControlGap * 2).coerceAtLeast(minimum)
    }

    private fun textHeight(measurer: TextMeasurer, text: String, style: TextStyle): Dp = with(density) {
        val bounds = Constraints(maxWidth = (criteriaWidth.roundToPx() - Layout.Space.roundToPx() * 2).coerceAtLeast(1))
        measurer.measure(text, style, constraints = bounds).size.height.toDp()
    }
}

@Composable
private fun SkillCriteriaColumn(grid: MatrixGeometry) {
    Column(Modifier.width(grid.criteriaWidth)) {
        SkillMetricCell("Критерий", 0, 0, grid.groupHeight + grid.headerHeight)
        grid.labels.forEachIndexed { index, (title, note) ->
            SkillMetricCell(title, index + 1, 0, grid.rowHeights[index], emphasis = note != null, note = note)
        }
    }
}

@Composable
private fun SkillEnvironmentColumn(
    snapshot: ExecutionSnapshot,
    version: ExecutionVersion,
    number: Int,
    column: Int,
    selected: Boolean,
    grid: MatrixGeometry,
    onSelect: () -> Unit,
) {
    val title = version.hypothesis?.let { "${it.name} · v${version.number ?: it.version}" } ?: version.title
    val name = if (version.planned == 1 && version.number != null) version.title else "$title · Повтор $number"
    val single = remember(version, number) {
        version.copy(results = listOfNotNull(version.results.getOrNull(number - 1)), planned = 1)
    }
    val values = remember(snapshot, single) { snapshot.repeatValues(single) }
    val trends = remember(snapshot, single) { snapshot.criterionTrends(single) }
    Column(Modifier.width(grid.valueWidth).environmentSelection(name, selected, onSelect)) {
        SkillMetricCell("Повтор $number", 0, column, grid.headerHeight, selected = selected, onSelect = onSelect)
        values.forEachIndexed { index, text ->
            val trend = trends.getOrNull(index) ?: when {
                text.endsWith("п.п.") && text.startsWith("+") -> 1
                text.endsWith("п.п.") && text.startsWith("-") -> -1
                else -> 0
            }
            SkillMetricCell(
                text, index + 1, column, grid.rowHeights[index],
                emphasis = grid.labels[index].second != null, trend = trend,
            )
        }
    }
}

/** Compare normalized means, even when versions contain different numbers of repeats. */
internal fun ExecutionSnapshot.criterionTrends(column: ExecutionVersion): List<Int> {
    val reference = previousVersion(column) ?: versions.firstOrNull { it.hypothesis == null }
    if (column.hypothesis == null || reference == null) return listOf()
    val count = criteria.size
    fun ExecutionVersion.average(index: Int): Double? {
        if (results.isEmpty() || results.size != planned || results.any { !it.restored }) return null
        val scores = results.mapNotNull { it.criterionScore(index, count) }
        return scores.takeIf { it.size == results.size }?.average()
    }
    return criteria.indices.map { index ->
        val before = reference.average(index) ?: return@map 0
        val after = column.average(index) ?: return@map 0
        if (before.levelPoints() == after.levelPoints()) 0 else after.compareTo(before)
    }
}

@Composable
private fun Modifier.environmentSelection(name: String, selected: Boolean, onSelect: () -> Unit): Modifier {
    val authoringInk = SkillTokens.current
    val source = remember { MutableInteractionSource() }
    val focused = source.collectIsFocusedAsState().value && HbFocusIndication.keyboardNavigation
    val hovered by source.collectIsHoveredAsState()
    val surface = when {
        selected -> authoringInk.ComparisonColumnSelection
        hovered -> authoringInk.ControlSurface
        else -> authoringInk.Canvas
    }
    return skillFocus().semantics {
        this.selected = selected
        contentDescription = name
    }.background(surface)
        .then(if (focused) Modifier.border(Layout.FrameStroke, authoringInk.MatrixMarker) else Modifier)
        .clickable(source, null, role = Role.Tab, onClick = onSelect)
}

@Composable
private fun SkillMetricCell(
    text: String,
    row: Int,
    column: Int,
    rowHeight: Dp,
    emphasis: Boolean = false,
    selected: Boolean = false,
    note: String? = null,
    trend: Int = 0,
    onSelect: () -> Unit = {},
) {
    val authoringInk = SkillTokens.current
    val header = row == 0
    val label = column == 0
    val surface = metricSurface(trend, header, emphasis)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
        if (header) heading()
        if (header && !label) onClick("Выбрать вариант") {
            onSelect()
            true
        }
        collectionItemInfo = CollectionItemInfo(row, 1, column, 1)
    }) {
        Box(
            Modifier.fillMaxWidth().height(rowHeight)
                .background(surface.copy(alpha = surface.alpha * SummaryTint)),
            contentAlignment = if (label) Alignment.CenterStart else Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.fillMaxWidth().align(Alignment.TopCenter).height(Layout.FrameStroke)
                    .background(authoringInk.MatrixMarker))
            }
            Column(
                Modifier.padding(horizontal = Layout.Space),
                horizontalAlignment = if (label) Alignment.Start else Alignment.CenterHorizontally,
            ) {
                val marker = when {
                    trend > 0 -> "↑ "
                    trend < 0 -> "↓ "
                    else -> ""
                }
                CellText(marker + text, label, header, emphasis || trend != 0, trend = trend)
                if (note != null) CellText(note, label = label, note = true)
            }
        }
        SkillComparisonDivider()
    }
}

@Composable
private fun CellText(
    text: String,
    label: Boolean,
    header: Boolean = false,
    emphasis: Boolean = false,
    note: Boolean = false,
    trend: Int = 0,
) {
    val workspaceInk = Colors.current
    val authoringInk = SkillTokens.current
    AuroraText(
        text,
        maxLines = if (header) HeaderLines else Int.MAX_VALUE,
        overflow = if (header) TextOverflow.Ellipsis else TextOverflow.Clip,
        style = matrixTextStyle(HbTypography.Label, header, emphasis).copy(
            textAlign = if (label) TextAlign.Start else TextAlign.Center,
            color = when {
                trend > 0 -> workspaceInk.DiffAddedInk
                trend < 0 -> workspaceInk.DiffDeletedInk
                note -> authoringInk.ComparisonNoteInk
                else -> authoringInk.MatrixInk
            },
        ),
    )
}

private fun matrixTextStyle(theme: TextStyle, header: Boolean = false, emphasis: Boolean = false) =
    theme.copy(
        fontSize = if (header) SkillTokens.ComparisonColHeaderSize else SkillTokens.DetailSize,
        fontWeight = if (header || emphasis) FontWeight.SemiBold else FontWeight.Normal,
        lineHeight = SkillTokens.ComparisonDetailLine,
        fontFeatureSettings = "tnum",
    )

@Composable
internal fun SkillComparisonDivider() {
    val authoringInk = SkillTokens.current
    Box(Modifier.fillMaxWidth().height(Layout.Stroke).background(authoringInk.MatrixOutline))
}

internal fun Double.skillNumber(): String = String.format(Locale.ROOT, "%.1f", this).removeSuffix(".0")

private const val SummaryTint = 0.6f
private const val HeaderLines = 2

@Composable
@ReadOnlyComposable
private fun metricSurface(trend: Int, header: Boolean, emphasis: Boolean): Color = when {
    trend > 0 -> Colors.current.DiffAddedSurface
    trend < 0 -> Colors.current.DiffDeletedSurface
    header -> SkillTokens.current.ControlSurface
    emphasis -> SkillTokens.current.ComparisonSummary
    else -> Color.Transparent
}
