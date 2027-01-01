package io.github.aequicor.heartbeat.designsystem.theme

import androidx.compose.ui.unit.Dp
import ru.aequicor.uikit.tokens.AuroraSpacing

/** Fallback spacing for non-composable measurements and intrinsic calculations. */
object HbSpacing {
    private val scale = AuroraSpacing()
    val None = Dp.Hairline
    val Xxs = scale.tiny
    val Xs = scale.extraSmall
    val S = scale.small
    val M = scale.large
    val L = scale.extraLarge
    val Xl = scale.extraExtraLarge
}
