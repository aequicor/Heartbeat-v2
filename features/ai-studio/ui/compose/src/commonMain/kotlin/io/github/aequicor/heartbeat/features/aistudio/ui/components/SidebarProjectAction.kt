package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.NavigationRow
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.aurora_project_new_chat_icon
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.new_project_session
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

@Composable
internal fun NewProjectSession(row: NavigationRow, onAction: (AiStudioAction) -> Unit) {
    val workspaceInk = AuroraColors.current
    SidebarAction(
        stringResource(Res.string.new_project_session, row.displayTitle()),
        { onAction(AiStudioAction.CreateSessionInProject(row.project)) },
        Modifier.width(AuroraLayout.NavigationSearchTarget),
    ) {
        Image(
            painterResource(Res.drawable.aurora_project_new_chat_icon), null,
            Modifier.size(AuroraLayout.Glyph),
            colorFilter = ColorFilter.tint(workspaceInk.NavigationIcon),
        )
    }
}
