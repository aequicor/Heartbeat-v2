package io.github.aequicor.heartbeat.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.designsystem.foundation.HbTypeScale
import io.github.aequicor.heartbeat.designsystem.foundation.HbTypeScales
import io.github.aequicor.heartbeat.designsystem.foundation.HbTypeStyle
import io.github.aequicor.heartbeat.designsystem.foundation.HbTypeWeights
import ru.aequicor.uikit.workspace.WorkspaceSize

/** Resolved type styles of the active scale and text scale. */
@Immutable
data class HbTypeStyles(
    val pageTitle: TextStyle,
    val sectionTitle: TextStyle,
    val paneTitle: TextStyle,
    val readingBody: TextStyle,
    val detail: TextStyle,
    val uiLabel: TextStyle,
    val caption: TextStyle,
    val code: TextStyle,
    val metadata: TextStyle,
)

/**
 * Text styles of the application, resolved from the portable type scale and the active text scale.
 *
 * The properties are composable, so a screen reads the styles the theme resolved for the current
 * user preference. Containers grow with the scale instead of clipping: the sizes are computed, not
 * fixed at the call site.
 */
object HbTypography {
    val PageTitle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalTypography.current.pageTitle

    val Title: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalTypography.current.sectionTitle

    val PaneTitle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalTypography.current.paneTitle

    val Body: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalTypography.current.readingBody

    val Label: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalTypography.current.uiLabel

    val WorkspaceFooterLabel: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = Detail.copy(fontSize = WorkspaceSize.FooterType, lineHeight = WorkspaceSize.SmallType)

    val WorkspaceLabel: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = Detail.copy(fontSize = WorkspaceSize.SmallType, lineHeight = WorkspaceSize.CaptionType)

    val CompactFileMetadata: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = Metadata.copy(fontSize = WorkspaceSize.MetadataType, lineHeight = WorkspaceSize.MenuType)

    val Detail: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalTypography.current.detail

    val Caption: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalTypography.current.caption

    val Code: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalTypography.current.code

    val Metadata: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalTypography.current.metadata
}

/** Resolves the portable scale at the user text scale. */
internal fun HbTypeScale.toStyles(
    textScale: Float,
    fontFamily: FontFamily? = null,
    platformStyle: PlatformTextStyle? = null,
    codeFontFamily: FontFamily = FontFamily.Monospace,
): HbTypeStyles = HbTypeStyles(
    pageTitle = pageTitle.scaled(textScale, fontFamily, platformStyle),
    sectionTitle = sectionTitle.scaled(textScale, fontFamily, platformStyle),
    paneTitle = paneTitle.scaled(textScale, fontFamily, platformStyle),
    readingBody = readingBody.scaled(textScale, fontFamily, platformStyle),
    detail = detail.scaled(textScale, fontFamily, platformStyle),
    uiLabel = uiLabel.scaled(textScale, fontFamily, platformStyle),
    caption = caption.scaled(textScale, fontFamily, platformStyle),
    code = code.scaled(textScale, codeFontFamily, platformStyle),
    metadata = metadata.scaled(textScale, fontFamily, platformStyle).copy(fontFeatureSettings = "tnum"),
)

internal fun HbTypeStyle.scaled(
    textScale: Float,
    fontFamily: FontFamily?,
    platformStyle: PlatformTextStyle?,
): TextStyle = TextStyle.Default.copy(
    fontFamily = fontFamily,
    fontSize = (size * textScale).sp,
    lineHeight = (lineHeight * textScale).sp,
    fontWeight = weight.toFontWeight(),
    fontSynthesis = FontSynthesis.None,
    letterSpacing = WorkspaceSize.NormalTracking,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    shadow = Shadow.None,
    platformStyle = platformStyle,
)

internal fun Int.toFontWeight(): FontWeight = when (this) {
    HbTypeWeights.Medium -> FontWeight.Medium
    HbTypeWeights.SemiBold -> FontWeight.SemiBold
    else -> FontWeight.Normal
}

/** Resolved styles of a scale at the neutral text scale, used as the local default. */
internal fun defaultTypeStyles(scale: HbTypeScale): HbTypeStyles = scale.toStyles(textScale = 1f)

/** Source scale of the default theme. */
internal fun defaultTypeScale(): HbTypeScale = HbTypeScales.Desktop
