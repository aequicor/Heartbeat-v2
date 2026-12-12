package io.github.aequicor.heartbeat.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Layout and surface roles of the full-screen PlantUML editor. */
object HbAuroraPlantUmlEditor {

    val HeaderBreakpoint = 1040.dp
    val HeaderHeight = 52.dp
    val CompactHeaderHeight = 44.dp
    val ViewBarHeight = 36.dp
    val FooterHeight = 44.dp
    val ToolSettingsHeight = 60.dp
    val GutterMinWidth = 44.dp
    val GutterInset = 8.dp
    val SourceStartInset = 12.dp
    val SourceEndInset = 20.dp
    val SourceTopInset = 12.dp
    val SourceBottomInset = 24.dp
    val ToolFieldWidth = 168.dp
    val ToolNarrowFieldWidth = 104.dp
    val ToolMessageFieldWidth = 236.dp
    val ToolActionWidth = 104.dp
    val ToolMarkSize = 22.dp
    const val SplitMinFraction = 0.3f
    const val SplitMaxFraction = 0.7f
    val SplitterWidth = 8.dp
    val SplitterLineWidth = 2.dp
    val PreviewInset = 20.dp
    val PreviewStatusInset = 12.dp
    val PreviewStatusRadius = 8.dp
    val PreviewGridStep = 24.dp
    const val PreviewMinScale = 0.25f
    const val PreviewMaxScale = 4f
    const val PreviewInitialScale = 1f
    const val PreviewBasePixelScale = 2f
    const val PreviewMaxPixelScale = 6f
    const val PreviewScaleThreshold = 0.25f
    const val PreviewRefreshDelayMs = 350L
    const val SourceRefreshDelayMs = 420L
    const val TypingHistoryWindowMs = 900L
    const val MaxSourceLength = 32_768
    const val HistoryLimit = 100
    val ChangedDot = 5.dp
    val SourceSurface = Color(0xFFFBFBFC)
    val PreviewSurface = Color(0xFFF6F7F5)
    val GutterDivider = Color(0xFFE7E7EA)
    val PreviewStatusSurface = Color(0xF2FFFFFF)
    val PreviewErrorSurface = Color(0xFFFFF6F5)
    val SplitHandle = Color(0xFFD9DBE0)
    val SplitHandleActive = Color(0xFF918B99)
    val PlaceholderInk = Color(0xFF8C8A93)
    val LineNumberInk = Color(0xFF8A8792)
    val SourceMetaSize = 11.sp
    val SourceMetaLine = 14.sp
    val SourceMetaPad = 2.dp
}
