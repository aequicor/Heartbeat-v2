package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors

internal data class AuroraRichInk(
    val codeBackground: Color,
    val link: Color,
    val linkHover: Color,
    val linkFocus: Color,
    val embeddedBlockOutline: Color? = null,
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
