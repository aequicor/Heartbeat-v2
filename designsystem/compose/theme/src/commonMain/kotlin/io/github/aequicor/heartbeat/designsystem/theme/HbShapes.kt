package io.github.aequicor.heartbeat.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Shape
import ru.aequicor.uikit.theme.Aurora

/** Semantic aliases for the shape roles supplied by AuroraTheme. */
object HbShapes {
    val Small: Shape
        @Composable
        @ReadOnlyComposable
        get() = Aurora.shapes.small

    val Medium: Shape
        @Composable
        @ReadOnlyComposable
        get() = Aurora.shapes.medium

    val Large: Shape
        @Composable
        @ReadOnlyComposable
        get() = Aurora.shapes.large
}
