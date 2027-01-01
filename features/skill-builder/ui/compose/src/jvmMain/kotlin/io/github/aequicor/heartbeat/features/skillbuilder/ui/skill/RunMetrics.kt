package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val TickMillis = 1_000L
private const val Minute = 60L
private const val AmountPrecision = 5

@Composable
internal fun RunMetrics(state: SkillState) {
    val authoringInk = Tokens.current
    val run = state.run ?: return
    val active = state.busy != null && state.activeRepeat > 0 && state.phase != null
    var current by remember(run.id, state.activeEnvironment, state.activeRepeat, active) { mutableLongStateOf(0) }
    LaunchedEffect(run.id, state.activeEnvironment, state.activeRepeat, active) {
        if (active) {
            val started = TimeSource.Monotonic.markNow()
            while (true) {
                delay(TickMillis)
                current = started.elapsedNow().inWholeMilliseconds
            }
        }
    }
    val metrics = run.executionMetrics(current, state.busy != null)
    if (metrics.isEmpty()) return
    Column(
        Modifier.padding(bottom = Layout.Space),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        metrics.forEach { SkillText(it, size = 13, color = authoringInk.FieldMuted) }
    }
}

internal fun ExecutionSnapshot.executionMetrics(current: Long, running: Boolean): List<String> = buildList {
    val done = results.filter { it.restored }
    val known = done.mapNotNull { it.elapsedMillis }
    if (known.isEmpty() && !running) return@buildList
    val elapsed = known.sum() + current
    val duration = if (known.size < done.size) "Измеренное время" else "Время исполнений"
    add("$duration · ${elapsed.durationText()}")
    if (running) {
        val left = planned - done.size
        if (known.isNotEmpty() && left > 0) {
            val remaining = (known.average() * left - current).toLong()
            val eta = if (remaining > 0) "около ${remaining.durationText()}" else "дольше обычного"
            add("До конца запланированных повторов · $eta. Без будущих доработок.")
        } else if (left > 0) add("Прогноз появится после первого повтора.")
    }
    if (done.isNotEmpty()) add(done.reportedCost())
}

internal fun List<ExecutionResult>.reportedCost(): String {
    val prices = flatMap { it.charges }.filter {
        it.amount?.let { value -> value.isFinite() && value >= 0.0 } == true &&
            it.currency?.matches(Regex("[A-Za-z]{3}")) == true
    }
    if (prices.isEmpty()) return "Стоимость исполнения и оценки · движок не сообщил цену"
    val expected = sumOf { maxOf(2, it.charges.size) }
    val coverage = if (prices.size == expected) "" else " · известна цена ${prices.size} из $expected вызовов"
    val sums = prices.groupBy { checkNotNull(it.currency).uppercase() }.toSortedMap()
    val amounts = sums.map { (currency, entries) ->
        val sum = entries.sumOf { BigDecimal.valueOf(checkNotNull(it.amount)) }
        val number = sum.setScale(AmountPrecision, RoundingMode.CEILING).stripTrailingZeros().toPlainString()
        "${number.replace('.', ',')} $currency"
    }
    return "Стоимость исполнения и оценки · ${amounts.joinToString(" + ")}$coverage"
}

internal fun Long.durationText(): String {
    val seconds = coerceAtLeast(0) / TickMillis
    if (seconds == 0L) return "меньше секунды"
    return if (seconds < Minute) "$seconds с" else "${seconds / Minute} мин ${seconds % Minute} с"
}
