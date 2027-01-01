package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens

private const val IconViewport = 24f
private const val PaperWidth = 31f
private const val PaperTilt = 6f
private const val BackTilt = -13f
private val PaperCenter = Offset(18f, 18f)
private val Timer = PathParser().parsePathString(
    "M12 6a8 8 0 1 0 8 8 8 8 0 0 0-8-8M10 2h4M12 6V3m0 11 3-4m3-3 1.5-1.5",
).toPath()
private val Pause = PathParser().parsePathString("M8 5v14M16 5v14").toPath()
private val Play = PathParser().parsePathString("M6 3v18l14-9z").toPath()
private val Paper = PathParser().parsePathString("M12 5h13q4 0 4 4v18q0 4-4 4H12q-4 0-4-4V9q0-4 4-4Z").toPath()
private val Back = PathParser().parsePathString("M6 2h13q4 0 4 4v18q0 4-4 4H6q-4 0-4-4V6q0-4 4-4Z").toPath()
private val Added = PathParser().parsePathString("M13 14h6M16 11v6").toPath()
private val Removed = PathParser().parsePathString("M18 23h6").toPath()
private val Outline = Stroke(1f)
private val Symbol = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val PauseStroke = Stroke(3f, cap = StrokeCap.Round)

@Composable
internal fun QueueTimer() {
    val authoringInk = Tokens.current
    Canvas(Modifier.size(Tokens.QueueClockSize)) {
        scale(size.width / IconViewport, pivot = Offset.Zero) {
            drawPath(Timer, authoringInk.QueueSecondary, style = Symbol)
        }
    }
}

@Composable
internal fun QueuePause(color: Color, diameter: Dp) {
    Canvas(Modifier.size(diameter)) {
        scale(size.width / IconViewport, pivot = Offset.Zero) {
            drawPath(Pause, color, style = PauseStroke)
        }
    }
}

@Composable
internal fun QueuePlay() {
    val authoringInk = Tokens.current
    Canvas(Modifier.size(Tokens.QueuePrimaryIcon)) {
        scale(size.width / IconViewport, pivot = Offset.Zero) { drawPath(Play, authoringInk.OnAction) }
    }
}

@Composable
internal fun QueueFilesIcon() {
    val authoringInk = Tokens.current
    Canvas(Modifier.size(Tokens.QueueFilesIconWidth, Tokens.QueueFilesIconHeight)) {
        scale(size.width / PaperWidth, pivot = Offset.Zero) {
            rotate(BackTilt, PaperCenter) {
                drawPath(Back, authoringInk.ControlSurface)
                drawPath(Back, authoringInk.QueueEdge, style = Outline)
            }
            rotate(PaperTilt, PaperCenter) {
                drawPath(Paper, authoringInk.Canvas)
                drawPath(Paper, authoringInk.QueueEdge, style = Outline)
                drawPath(Added, authoringInk.QueueFileAdded, style = Symbol)
                drawPath(Removed, authoringInk.BreakpointDot, style = Symbol)
            }
        }
    }
}
