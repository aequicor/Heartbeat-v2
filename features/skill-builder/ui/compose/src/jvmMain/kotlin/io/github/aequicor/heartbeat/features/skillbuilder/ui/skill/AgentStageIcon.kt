package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens

private const val IconViewport = 24f
private val IconStroke = Stroke(width = 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val Bulb = PathParser().parsePathString("M9 17c0-3-4-4-4-8a7 7 0 1 1 14 0c0 4-4 5-4 8z M10 21h4").toPath()
private val Criteria = PathParser().parsePathString("M4 6l2 2l3 -4 M11 7h9 M4 13l2 2l3 -4 M11 14h9").toPath()
private val Play = PathParser().parsePathString("M6 4v16l14-8z").toPath()
private val Check = PathParser().parsePathString("M5 12.5l4.5 4.5L19 6.5").toPath()

@Composable
internal fun AgentStageIcon(stage: Stage) {
    val authoringInk = Tokens.current
    when (stage) {
        Stage.Assistant -> WorkingRobot(active = false, ink = authoringInk.Ink)
        Stage.Generation -> StageGlyph(Bulb, authoringInk.HeaderGeneration)
        Stage.Criteria, Stage.Preparation -> StageGlyph(Criteria, authoringInk.HeaderCriteria)
        Stage.Execution -> StageGlyph(Play, authoringInk.HeaderExecution)
        Stage.Assessment -> StageGlyph(Check, authoringInk.HeaderAssessment)
    }
}

@Composable
private fun StageGlyph(path: Path, tint: Color) {
    Canvas(Modifier.size(Tokens.HeaderIcon)) {
        scale(size.width / IconViewport, pivot = Offset.Zero) {
            drawPath(path, tint, style = IconStroke)
        }
    }
}
