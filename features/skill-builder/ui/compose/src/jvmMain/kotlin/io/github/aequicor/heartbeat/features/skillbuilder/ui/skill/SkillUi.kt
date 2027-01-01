package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import ru.aequicor.uikit.workspace.AuthoringLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

internal object SkillUi {

    val surface @Composable @ReadOnlyComposable get() = AuthoringLayout.current.ControlSurface
    val ink @Composable @ReadOnlyComposable get() = AuthoringLayout.current.Ink
    val line @Composable @ReadOnlyComposable get() = AuthoringLayout.current.Outline
    val shape = WorkspaceShapes.rounded(AuthoringLayout.ControlRadius)
}
