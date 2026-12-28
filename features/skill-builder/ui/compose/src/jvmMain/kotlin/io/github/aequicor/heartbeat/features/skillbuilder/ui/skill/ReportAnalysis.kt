package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionVersion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate

internal fun interpretGate(snapshot: ExecutionSnapshot, result: ExecutionResult): String {
    if (snapshot.rubric.criteria.none { it.gate != null }) {
        return "Обязательные пороги не заданы. Результат зависит от оценок и весов критериев."
    }
    val failed = snapshot.rubric.criteria.mapIndexedNotNull { index, criterion ->
        val threshold = criterion.gate ?: return@mapIndexedNotNull null
        val level = result.levels.getOrNull(index) ?: return@mapIndexedNotNull null
        criterion.title.takeIf { level < threshold }
    }
    return when {
        failed.isNotEmpty() -> "Ниже обязательного порога — ${failed.joinToString()}. " +
            "Высокие оценки по другим критериям не компенсируют этот результат."
        result.gate == Gate.Failed -> "Обязательный порог не достигнут. Общего балла для допуска недостаточно."
        result.gate == Gate.Passed -> "Обязательные условия выполнены. При выборе версии следует учесть регрессии."
        else -> "По сохранённым данным нельзя подтвердить прохождение обязательного порога."
    }
}

internal fun conclusion(rows: List<ExecutionResult>, result: ExecutionResult): String {
    val scores = rows.mapNotNull { it.quality }
    return when {
        result !in rows -> "Для вывода нужна завершённая оценка этого повтора. Повторите проверку с той же рубрикой."
        scores.size == 1 -> "Одного повтора мало для вывода об устойчивости. Повторите запуск."
        scores.min() != scores.max() -> "Результат меняется от запуска к запуску. Сопоставьте доказательства " +
            "лучшего и худшего повторов и повторите проверку на тех же входных данных."
        else -> "В оценённых повторах итог совпал. Чтобы проверить применимость вывода, измените один входной " +
            "параметр, сохранив рубрику и остальные условия."
    }
}

internal fun abstractText(snapshot: ExecutionSnapshot, column: ExecutionVersion, result: ExecutionResult): String {
    val name = column.hypothesis?.let { "«${it.name}», версия ${column.number ?: it.version}" }
        ?: "Исходное окружение"
    val gate = result.gate?.takeIf { snapshot.rubric.criteria.any { criterion -> criterion.gate != null } }
    val outcome = result.displayFailure?.message ?: result.assessmentGap() ?: gate?.label()
        ?: result.quality?.let { "взвешенная оценка ${it.skillPoints()}%" } ?: "нет итоговой оценки"
    return "$name. Повтор ${result.number}. ${outcome.trimEnd('.').replaceFirstChar { it.uppercase() }}."
}

internal fun variation(snapshot: ExecutionSnapshot, rows: List<ExecutionResult>): String? {
    if (rows.size < 2) return null
    val spread = snapshot.criteria.indices.mapNotNull { index ->
        val scores = rows.mapNotNull { it.criterionScore(index, snapshot.criteria.size) }
        if (scores.size == rows.size) index to (scores.max() - scores.min()) else null
    }
    val largest = spread.maxOfOrNull { it.second }
    return when (largest) {
        null -> null
        0.0 -> "По всем сопоставимым критериям оценки совпали."
        else -> {
            val names = spread.filter { it.second == largest }.joinToString { "«${snapshot.criteria[it.first]}»" }
            "Наибольший разброс оценок наблюдается по критериям $names. " +
                "Разница между крайними значениями составляет ${largest.levelPoints()} по шкале от нуля до единицы."
        }
    }
}

internal fun technicalEvidence(result: ExecutionResult, file: DiffFile): String {
    val name = file.path.substringAfterLast('/')
    val linked = result.evidence.any { name in it } || result.finalOutcomes.any { name in it.detail }
    return if (linked) "В материалах проверки упомянут файл ${file.path}. Ниже приведена часть правки. " +
        "Чтобы установить её влияние, нужен контрольный запуск без этой правки."
    else "В файле ${file.path} сохранена следующая правка. Прямой связи между ней и оценкой " +
        "в материалах проверки не зафиксировано."
}
