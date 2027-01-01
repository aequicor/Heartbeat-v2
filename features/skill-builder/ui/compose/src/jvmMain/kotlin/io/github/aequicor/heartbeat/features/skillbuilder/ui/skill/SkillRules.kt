package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val RuleTextSize = 13
private const val Expanded = 180f

@Composable
internal fun RuleDisclosure(label: String, expanded: Boolean, onToggle: () -> Unit) {
    val authoringInk = Tokens.current
    Row(
        Modifier.skillFocus().semantics {
            stateDescription = if (expanded) "Развёрнуто" else "Свёрнуто"
        }.clickable(role = Role.Button) { onToggle() }.heightIn(min = Tokens.ActionHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        SkillText(label, bold = true, size = RuleTextSize)
        HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) Expanded else 0f),
            tint = authoringInk.HeaderMuted, size = Layout.MessageMenuChevron)
    }
}
