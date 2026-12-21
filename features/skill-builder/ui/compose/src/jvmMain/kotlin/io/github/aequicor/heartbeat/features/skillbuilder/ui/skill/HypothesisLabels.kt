package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.ink
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.line
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.shape
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.surface

@Composable
internal fun HypothesisBadges(h: Hypothesis, changes: HypothesisChanges) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
        HypothesisBadge(if (h.selected) "В очереди" else "Пропустить при запуске")
        if (changes.name != null) HypothesisBadge("Название")
        if (changes.description != null) HypothesisBadge("Описание")
        if (changes.prompt != null) HypothesisBadge("Промпт")
        if (changes.files.isNotEmpty()) HypothesisBadge("Настройки · ${changes.files.size}")
        if (!h.draft.isNullOrBlank()) HypothesisBadge("Есть черновик доработки")
    }
}

@Composable
private fun HypothesisBadge(value: String) {
    SkillText(
        value,
        Modifier.background(surface, shape).padding(horizontal = Layout.Space, vertical = Layout.SmallGap),
        size = 12,
        color = Colors.Muted,
    )
}

@Composable
internal fun HypothesisDescription(value: String) {
    if (value.isBlank()) return
    val formatted = remember(value) {
        buildAnnotatedString {
            value.lines().forEachIndexed { index, line ->
                if (index > 0) append("\n")
                val heading = line.startsWith("#")
                val text = if (heading) line.trimStart('#', ' ') else line.replace(Regex("^[-*] "), "• ")
                val tokens = Regex("([*][*][^*]+[*][*]|`[^`]+`)")
                var cursor = 0
                withStyle(SpanStyle(fontWeight = if (heading) FontWeight.SemiBold else FontWeight.Normal)) {
                    tokens.findAll(text).forEach { match ->
                        append(text.substring(cursor, match.range.first))
                        val bold = match.value.startsWith("**")
                        withStyle(SpanStyle(fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)) {
                            append(
                                if (bold) match.value.removeSurrounding("**")
                                else match.value.removeSurrounding("`"),
                            )
                        }
                        cursor = match.range.last + 1
                    }
                    append(text.substring(cursor))
                }
            }
        }
    }
    BasicText(formatted, style = HbTypography.Body.copy(color = ink, fontSize = SkillTokens.BodySize))
}
