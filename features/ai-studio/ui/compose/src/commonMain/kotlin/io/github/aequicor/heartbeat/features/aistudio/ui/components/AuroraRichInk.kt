package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceColorsRoles

internal data class AuroraRichInk(
    val codeBackground: Color,
    val link: Color,
    val linkHover: Color,
    val linkFocus: Color,
    val embeddedBlockOutline: Color? = null,
    val syntax: WorkspaceColorsRoles = AuroraColors,
)

@Suppress("CompositionLocalAllowlist", "NoNonPrivateGlobalVariables")
internal val MessageRichInk = AuroraRichInk(
    codeBackground = AuroraColors.WorkHover,
    link = AuroraColors.DesktopPrimaryAction,
    linkHover = AuroraColors.WorkHover,
    linkFocus = AuroraColors.Lavender,
)

@Suppress("CompositionLocalAllowlist", "NoNonPrivateGlobalVariables")
internal val RequestRichInk = AuroraRichInk(
    codeBackground = AuroraColors.RequestField,
    link = AuroraColors.Lavender,
    linkHover = AuroraColors.RequestSelected,
    linkFocus = AuroraColors.RequestTrack,
)

@Suppress("NoNonPrivateGlobalVariables")
internal val WorkDetailRichInk = MessageRichInk.copy(embeddedBlockOutline = AuroraColors.WorkDivider)

@Suppress("CompositionLocalAllowlist", "NoNonPrivateGlobalVariables")
internal val LocalAuroraRichInk = staticCompositionLocalOf { MessageRichInk }

@Composable
internal fun currentMessageRichInk(): AuroraRichInk {
    val colors = AuroraColors.current
    return AuroraRichInk(
        colors.WorkHover, colors.DesktopPrimaryAction, colors.WorkHover, colors.Lavender, syntax = colors,
    )
}

@Composable
internal fun currentRequestRichInk(): AuroraRichInk {
    val colors = AuroraColors.current
    return AuroraRichInk(
        colors.RequestField, colors.Lavender, colors.RequestSelected, colors.RequestTrack, syntax = colors,
    )
}

@Composable
internal fun currentWorkDetailRichInk(): AuroraRichInk =
    currentMessageRichInk().copy(embeddedBlockOutline = AuroraColors.current.WorkDivider)

@Composable
internal fun currentAuroraRichInk(): AuroraRichInk {
    val ink = LocalAuroraRichInk.current
    return when (ink) {
        MessageRichInk -> currentMessageRichInk()
        RequestRichInk -> currentRequestRichInk()
        WorkDetailRichInk -> currentWorkDetailRichInk()
        else -> ink
    }
}
