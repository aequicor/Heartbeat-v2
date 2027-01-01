package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun BoxScope.SkillRequests(
    state: SkillState,
    visible: Boolean,
    onAction: (SkillAction) -> Unit,
    onClose: () -> Unit,
) {
    val drafts = remember(state.current?.id) { RequestDrafts() }
    SideEffect(state.requests) {
        val active = state.requests.map { it.copy(sending = false) }.toSet()
        drafts.answers.keys.retainAll(active)
        if (active.none { it.permission == drafts.security }) drafts.security = null
        if (active.none { it.session to it.id == drafts.selected }) drafts.selected = null
    }
    if (!visible) return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = (maxWidth - Tokens.RequestPanelEnd * 2).coerceIn(Layout.Stroke, Tokens.RequestPanelWidth)
        val height = (maxHeight - Tokens.RequestPanelTop - Tokens.RequestPanelInset).coerceAtLeast(Layout.Stroke)
        Popup(
            alignment = Alignment.TopEnd,
            onDismissRequest = onClose,
            properties = PopupProperties(focusable = true, dismissOnClickOutside = true),
        ) {
            RequestSurface(onClose, Modifier
                .padding(horizontal = Tokens.RequestPanelEnd)
                .padding(top = Tokens.RequestPanelTop, bottom = Tokens.RequestPanelInset)
                .widthIn(max = width).heightIn(max = height)) {
                key(state.current?.id) { RequestContent(state, drafts, onAction, onClose) }
            }
        }
    }
}

@Composable
private fun RequestSurface(onClose: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val shape = workspaceShapes.rounded(Tokens.RequestPanelRadius)
    val focus = remember { FocusRequester() }
    SideEffect(Unit) { focus.requestFocus() }
    Column(
        modifier.fillMaxWidth().shadow(Tokens.RequestsShadow, shape).background(authoringInk.Canvas, shape)
            .border(Layout.Stroke, authoringInk.RequestPanelOutline, shape)
            .onPreviewKeyEvent {
                if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) { onClose(); true } else false
            }
            .focusRequester(focus).focusable().verticalScroll(rememberScrollState())
            .padding(vertical = Layout.Stroke).padding(Tokens.RequestPanelInset),
        verticalArrangement = Arrangement.spacedBy(Tokens.RequestGap),
    ) {
        RequestTitle(onClose)
        content()
    }
}

private class RequestDrafts {

    var security by mutableStateOf<Boolean?>(null)
    var selected by mutableStateOf<Pair<String, String>?>(null)
    val answers = mutableStateMapOf<AgentRequest, Map<String, List<String>>>()
}

@Composable
private fun RequestContent(
    state: SkillState,
    drafts: RequestDrafts,
    onAction: (SkillAction) -> Unit,
    onClose: () -> Unit,
) {
    val security = drafts.security ?: state.requests.firstOrNull()?.permission ?: true
    val entries = state.requests.filter { it.permission == security }
    val current = entries.firstOrNull { it.session to it.id == drafts.selected } ?: entries.firstOrNull()
    var previous by remember { mutableStateOf<AgentRequest?>(null) }
    var response by remember { mutableStateOf<SkillAction.Answer?>(null) }
    SideEffect(current) { if (current != null) previous = current }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.RequestGap)) {
        val last = previous
        when {
            state.requests.isEmpty() && state.deliveryUnknown ->
                DeliveryNotice(state, { onAction(SkillAction.CheckDelivery) })
            state.requests.isEmpty() && last != null -> RequestFinished(state, last, response, onClose)
            state.requests.isEmpty() -> NoRequests()
            else -> {
                val permissions = state.requests.count { it.permission }
                RequestTabs(permissions, state.requests.size - permissions, security, { drafts.security = it })
                if (current == null) RequestText("Нет ожидающих запросов", size = Tokens.RequestEmpty)
                else key(current.session, current.id) {
                    RequestSelection(entries, current, { drafts.selected = it.session to it.id })
                    val context = state.requestContext(current)
                    RequestContext(context)
                    RequestEntry(context, current, drafts, onClose) { action ->
                        if (action is SkillAction.Answer) response = action
                        onAction(action)
                    }
                }
            }
        }
    }
}

private fun SkillState.requestContext(request: AgentRequest): SkillState {
    val owner = chats.entries.firstOrNull { request in it.value.requests }
    return when {
        request in assistant.requests -> copy(
            busy = SkillState.Stage.Assistant.label,
            activeEnvironment = null, runningStage = SkillState.Stage.Assistant,
        )
        owner != null -> copy(
            step = SkillState.Step.Hypotheses,
            busy = "Доработка · " + current?.drafts?.get(owner.key)?.name.orEmpty(),
            activeEnvironment = null, runningStage = null,
        )
        else -> this
    }
}

@Composable
private fun NoRequests() {
    val authoringInk = Tokens.current
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.RequestGap)) {
        RequestText("Нет ожидающих запросов", size = Tokens.RequestEmpty, weight = FontWeight.Medium)
        RequestText("Опросники и запросы разрешений появятся здесь, когда потребуется ваше участие.",
            color = authoringInk.RequestMuted)
    }
}

@Composable
private fun RequestFinished(
    state: SkillState,
    previous: AgentRequest,
    response: SkillAction.Answer?,
    onClose: () -> Unit,
) {
    val authoringInk = Tokens.current
    val attempted = response?.request == previous.copy(sending = false)
    val declined = response?.option == "decline"
    val key = previous.session to previous.id
    val accepted = state.requestReceipt == key || state.assistant.receipt == key ||
        state.chats.values.any { it.receipt == key }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.RequestGap)) {
        when {
            attempted && declined -> {
                RequestHeading("Запрос отменён")
                RequestText("Ответ не отправлен.", color = authoringInk.RequestMuted)
            }
            accepted -> {
                RequestHeading("Ответ принят")
                RequestText("Агент подтвердил ответ.", color = authoringInk.RequestMuted)
            }
            attempted && state.busy != null -> {
                RequestHeading("Запрос закрыт")
                RequestText("Ответ передан в сессию.", color = authoringInk.RequestMuted)
            }
            else -> {
                RequestContext(state)
                RequestHeading("Запрос больше не актуален")
                RequestText("Сессия завершена или запрос отменён движком. Ответ не будет отправлен.",
                    size = Tokens.RequestBody, color = authoringInk.RequestMuted)
            }
        }
        RequestButton("Закрыть", onClose, Modifier.fillMaxWidth(), compact = true)
    }
}

@Composable
private fun DeliveryNotice(state: SkillState, onCheck: () -> Unit) {
    val authoringInk = Tokens.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.RequestGap)) {
        RequestHeading("Нет подтверждения от агента")
        RequestText(state.deliveryMessage ?: "Сначала проверьте статус запроса", color = authoringInk.RequestMuted)
        RequestButton("Проверить статус", onCheck, enabled = state.busy == null)
    }
}

@Composable
private fun RequestEntry(
    state: SkillState,
    request: AgentRequest,
    drafts: RequestDrafts,
    onClose: () -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    val authoringInk = Tokens.current
    val answers = drafts.answers[request].orEmpty()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.RequestGap)) {
        when {
            request.sending -> SendingNotice()
            request.permission -> SecurityQuestion(request, state, onAction)
            else -> Questionnaire(request, state, answers, { drafts.answers[request] = it }, onClose, onAction)
        }
        val failure = state.failure?.message
        if (failure != null) RequestText(failure, color = authoringInk.RequestMuted)
    }
}

@Composable
private fun SendingNotice() {
    val authoringInk = Tokens.current
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.RequestSmallGap)) {
        RequestHeading("Отправка ответа…")
        RequestText("Подтверждения ещё нет. Повторная отправка недоступна", color = authoringInk.RequestMuted)
    }
}

@Composable
internal fun RequestHeading(title: String, modifier: Modifier = Modifier) {
    RequestText(title, modifier, Tokens.RequestQuestion, FontWeight.SemiBold)
}
