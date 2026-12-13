package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens

/** Screenshot columns share the available width, keeping row identifiers narrow. */
@Composable
internal fun MarkdownTable(table: MarkdownBlock.Table) {
    val rows = table.rows
    val columns = rows.first().indices
    val pictures = remember(table) { columns.filter { i -> rows.any { it[i].hasPictures() } } }
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(SkillUi.shape).border(Layout.Stroke, Tokens.Outline, SkillUi.shape)
            .semantics { collectionInfo = CollectionInfo(rows.size, columns.count()) },
    ) {
        val labelWidth = Tokens.MarkdownLabelMinWidth
        val available = maxWidth - labelWidth * (columns.count() - pictures.size)
        val pictureWidth = (available / pictures.size.coerceAtLeast(1)).coerceAtLeast(Tokens.MarkdownPictureMinWidth)
        val textWidth = (maxWidth / columns.count()).coerceAtLeast(labelWidth)
        val totalWidth = if (pictures.isEmpty()) textWidth * columns.count()
        else pictureWidth * pictures.size + labelWidth * (columns.count() - pictures.size)
        Column(Modifier.horizontalScroll(rememberScrollState()).width(totalWidth)) {
            rows.forEachIndexed { r, cells ->
                val background = if (r == 0) Tokens.ControlSurface else Tokens.Canvas
                Row(Modifier.background(background)) {
                    cells.forEachIndexed { c, cell ->
                        val width = when {
                            pictures.isEmpty() -> textWidth
                            c in pictures -> pictureWidth
                            else -> labelWidth
                        }
                        MarkdownContent(
                            cell,
                            Modifier.width(width).padding(Layout.Space).semantics {
                                collectionItemInfo = CollectionItemInfo(r, 1, c, 1)
                                if (r == 0) heading()
                            },
                            header = r == 0,
                        )
                    }
                }
                if (r != rows.lastIndex) SkillComparisonDivider()
            }
        }
    }
}
