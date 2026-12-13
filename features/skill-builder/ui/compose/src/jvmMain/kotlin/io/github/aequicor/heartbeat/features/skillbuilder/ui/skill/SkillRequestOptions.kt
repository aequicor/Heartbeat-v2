package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest.Field

@Composable
internal fun RequestFields(
    request: AgentRequest,
    answers: Map<String, List<String>>,
    onChange: (Map<String, List<String>>) -> Unit,
) {
    val single = request.fields.singleOrNull()
    val title = request.title.ifBlank { single?.title.orEmpty() }
    if (title.isNotBlank()) RequestText(title, size = Tokens.RequestQuestion, weight = FontWeight.SemiBold)
    request.fields.forEach { field ->
        if (single == null || title.isBlank()) {
            val suffix = if (field.required) " *" else ""
            RequestText(field.title + suffix, size = Tokens.RequestBody, weight = FontWeight.Medium)
        }
        RequestChoices(field, answers[field.id].orEmpty()) { onChange(answers + (field.id to it)) }
    }
}

@Composable
private fun RequestChoices(field: Field, selected: List<String>, onChange: (List<String>) -> Unit) {
    val group = if (field.multiple) Modifier else Modifier.selectableGroup()
    Column(group.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.RequestGap)) {
        field.options.forEach { (value, label) ->
            RequestOption(label, value in selected, field.multiple) {
                val next = when {
                    !field.multiple -> listOf(value)
                    value in selected -> selected - value
                    else -> selected + value
                }
                onChange(next)
            }
        }
        if (field.freeText) {
            val text = selected.firstOrNull { it !in field.options }.orEmpty()
            SkillField(text, "Ваш ответ", {
                val choices = if (field.multiple) selected.filter(field.options::containsKey) else listOf()
                onChange(if (it.isEmpty()) choices else choices + it)
            })
        }
    }
}

@Composable
private fun RequestOption(label: String, selected: Boolean, multiple: Boolean, onSelect: () -> Unit) {
    val shape = RoundedCornerShape(Tokens.RequestControlRadius)
    val edge = if (selected) Tokens.RequestSelectedOutline else Tokens.RequestAnswerOutline
    val source = remember { MutableInteractionSource() }
    val hit = if (multiple) Modifier.toggleable(selected, source, null, role = Role.Checkbox) { onSelect() }
    else Modifier.selectable(selected, source, null, role = Role.RadioButton, onClick = onSelect)
    Row(
        Modifier.fillMaxWidth().heightIn(min = Tokens.RequestAnswerHeight).clip(shape)
            .background(if (selected) Tokens.RequestControlSurface else Tokens.Canvas)
            .border(Layout.Stroke, edge, shape).then(hit)
            .padding(horizontal = Tokens.RequestOperationInset, vertical = Tokens.RequestSmallGap),
        horizontalArrangement = Arrangement.spacedBy(Tokens.RequestAnswerGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val markShape = if (multiple) RoundedCornerShape(Tokens.ChoiceRadius) else CircleShape
        val markEdge = if (selected) Tokens.RequestPrimary else Tokens.RequestRadioOutline
        Box(Modifier.size(Tokens.RequestRadioSize).background(Tokens.Canvas, markShape)
            .border(Layout.Stroke, markEdge, markShape), contentAlignment = Alignment.Center) {
            if (selected) {
                if (multiple) HbIcon(HbIconGlyph.Check, tint = Tokens.RequestPrimary, size = Tokens.RequestRadioSize)
                else Box(Modifier.size(Tokens.RequestRadioMark).background(Tokens.RequestPrimary, CircleShape))
            }
        }
        RequestText(label, size = Tokens.RequestBody)
    }
}
