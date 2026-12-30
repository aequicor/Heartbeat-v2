package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

internal fun JsonObject.breakpointEdits(): Map<String, Set<Int>> = keys.associateWith { id ->
    val values = checkNotNull(arrayField(id))
    val positions = values.map { item ->
        val number = (item as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        requireNotNull(number) { "В breakpoints укажите номера повторов целыми числами." }
    }.toSet()
    require(positions.size == values.size) { "Номер повтора в breakpoints указан дважды." }
    positions
}

internal fun Experiment.withBreakpoints(edits: Map<String, Set<Int>>): Experiment {
    val points = breakpoints.toMutableMap()
    for ((id, positions) in edits) {
        require(id == "baseline" || hypotheses.any { it.id == id }) { "Гипотеза для точки остановки не найдена." }
        require(positions.all { it in 1..repeats }) {
            "Номер повтора для точки остановки должен быть от 1 до $repeats."
        }
        if (positions.isEmpty()) points.remove(id) else points[id] = positions
    }
    return copy(breakpoints = points)
}

/** A reduction in repeats leaves existing positions dormant. Only deleted cards lose their points. */
internal fun Experiment.checkedBreakpoints(base: Experiment): Experiment {
    val removed = base.hypotheses.map { it.id }.toSet() - hypotheses.map { it.id }.toSet()
    val points = breakpoints.toMutableMap()
    for ((id, positions) in breakpoints) {
        if (positions != base.breakpoints[id]) {
            require(id == "baseline" || hypotheses.any { it.id == id }) { "Неизвестная точка остановки." }
            require(positions.all { it in 1..repeats }) { "Проверьте номера повторов в точках остановки." }
        } else if (id in removed) {
            points.remove(id)
        }
    }
    return if (points == breakpoints) this else copy(breakpoints = points)
}
