package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing

/**
 * The only place in the kit where a raw dp is allowed. Every value is a named decision, so the
 * `verifyUiKit` gate can reject a magic number anywhere else in the catalog sources.
 *
 * Spacing that already has a token uses [HbSpacing] directly; this object only holds geometry that
 * the Aurora token set does not cover yet, such as the preview frame and the command palette.
 */
internal object KitMetrics {
    val Border = 1.dp
    val FocusBorder = 2.dp
    val SelectionBar = 2.dp
    val CardMinHeight = 64.dp
    val PreviewFrameMinHeight = 240.dp
    val PreviewFrameWidth = 720.dp
    val CommandPaletteWidth = 720.dp
    val CommandPaletteMaxHeight = 440.dp
    val CommandSearchPadding = HbSpacing.S
    val CommandFooterGap = HbSpacing.S
    val MeterWidth = 440.dp
    val IllustrationSize = 220.dp
    val IllustrationStroke = 3.dp
    val IllustrationInset = 18.dp
    val LogoWidth = 200.dp
    val LogoHeight = 72.dp
    val IconLarge = 32.dp
    val IconMedium = 24.dp
    val IconSmall = 18.dp
    val SwatchSize = 56.dp
    val SidebarWidth = 268.dp
    val ListWidth = 332.dp
    val DocsMaxWidth = 880.dp
    val DocsGap = HbSpacing.L
    val CatalogPadding = HbSpacing.M
    val ListRowMinHeight = 52.dp
    val KeyColumnWidth = 96.dp
    val BreakpointCompact = 1180.dp
    val SearchMinWidth = 240.dp
    val EmptyMinHeight = 220.dp
    val CodeBlockMaxHeight = 360.dp
    val DebugLabelWidth = 176.dp
    val SectionRowMinHeight = 44.dp
    val DocsBottomSpacing = HbSpacing.Xl
    val CaptureTileWidth = 620
    val CaptureTileHeight = 460
    val CaptureColumns = 2
}
