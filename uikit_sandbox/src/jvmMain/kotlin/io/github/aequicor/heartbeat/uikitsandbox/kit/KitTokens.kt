package io.github.aequicor.heartbeat.uikitsandbox.kit

import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import ru.aequicor.uikit.workspace.WorkspaceSize

/**
 * The only place in the kit where a raw dp is allowed. Every value is a named decision, so the
 * `verifyUiKit` gate can reject a magic number anywhere else in the catalog sources.
 *
 * Spacing that already has a token uses [HbSpacing] directly; this object only holds geometry that
 * the Aurora token set does not cover yet, such as the preview frame and the command palette.
 */
internal object KitMetrics {
    val Border = WorkspaceSize.Stroke
    val SelectionBar = WorkspaceSize.Indicator
    val CardMinHeight = WorkspaceSize.CardMinHeight
    val PreviewFrameMinHeight = WorkspaceSize.PreviewFrameMinHeight
    val PreviewFrameWidth = WorkspaceSize.PreviewFrameWidth
    val CommandPaletteWidth = WorkspaceSize.CommandPaletteWidth
    val CommandPaletteMaxHeight = WorkspaceSize.CommandPaletteMaxHeight
    val CommandSearchPadding = HbSpacing.S
    val CommandFooterGap = HbSpacing.S
    val MeterWidth = WorkspaceSize.MeterWidth
    val IllustrationSize = WorkspaceSize.IllustrationSize
    val IllustrationStroke = WorkspaceSize.IllustrationStroke
    val IllustrationInset = WorkspaceSize.IllustrationInset
    val LogoWidth = WorkspaceSize.LogoWidth
    val LogoHeight = WorkspaceSize.LogoHeight
    val IconLarge = WorkspaceSize.IconLarge
    val IconMedium = WorkspaceSize.IconMedium
    val IconSmall = WorkspaceSize.IconSmall
    val SwatchSize = WorkspaceSize.SwatchSize
    val SidebarWidth = WorkspaceSize.KitTokensSidebarWidth
    val ListWidth = WorkspaceSize.ListWidth
    val DocsMaxWidth = WorkspaceSize.DocsMaxWidth
    val DocsGap = HbSpacing.L
    val CatalogPadding = HbSpacing.M
    val ListRowMinHeight = WorkspaceSize.ListRowMinHeight
    val KeyColumnWidth = WorkspaceSize.KeyColumnWidth
    val BreakpointCompact = WorkspaceSize.BreakpointCompact
    val SearchMinWidth = WorkspaceSize.SearchMinWidth
    val EmptyMinHeight = WorkspaceSize.EmptyMinHeight
    val CodeBlockMaxHeight = WorkspaceSize.CodeBlockMaxHeight
    val DebugLabelWidth = WorkspaceSize.DebugLabelWidth
    val SectionRowMinHeight = WorkspaceSize.SectionRowMinHeight
    val DocsBottomSpacing = HbSpacing.Xl
    val CaptureTileWidth = 620
    val CaptureTileHeight = 460
    val CaptureColumns = 2
}
