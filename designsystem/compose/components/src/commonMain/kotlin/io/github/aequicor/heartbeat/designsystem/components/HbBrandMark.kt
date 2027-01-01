package io.github.aequicor.heartbeat.designsystem.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import io.github.aequicor.heartbeat.designsystem.resources.Res
import io.github.aequicor.heartbeat.designsystem.resources.heartbeat_lab_logo
import io.github.aequicor.heartbeat.designsystem.resources.heartbeat_lab_mark
import org.jetbrains.compose.resources.imageResource
import org.jetbrains.compose.resources.painterResource
import ru.aequicor.uikit.theme.Aurora
import ru.aequicor.uikit.workspace.WorkspaceSize

public const val HbAppName: String = "Heartbeat Lab"

@Composable
public fun HbBrandMark(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(Res.drawable.heartbeat_lab_mark),
        contentDescription = null,
        modifier = modifier,
    )
}

// The supplied raster has an empty gutter at 70% between the wordmark and the LAB badge.
private const val WordmarkFraction = 0.70f

@Composable
public fun HbBrandLogo(modifier: Modifier = Modifier) {
    val colors = Aurora.colors
    val foreground = if (colors.isDark) {
        Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            drawRect(
                colors.textPrimary,
                size = Size(size.width * WordmarkFraction, size.height),
                blendMode = BlendMode.SrcIn,
            )
        }
    } else Modifier
    Image(
        painter = BitmapPainter(imageResource(Res.drawable.heartbeat_lab_logo), filterQuality = FilterQuality.High),
        contentDescription = HbAppName,
        modifier = modifier.size(width = WorkspaceSize.WordmarkWidth, height = WorkspaceSize.WordmarkHeight)
            .then(foreground),
    )
}
