package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

/** Read old experiment records and display their checks. New runs never execute these stored commands. */
@Serializable
public data class VerificationPlan(
    val build: String = "",
    val tests: String = "",
    val diagnostics: String = "",
    val task: Case = Case(),
    val counterexample: Case = Case(),
) {

    @Serializable
    public data class Case(val prompt: String = "", val expected: String = "") {

        val configured: Boolean get() = prompt.isNotBlank() || expected.isNotBlank()
    }

    internal val commands: List<Pair<String, String>>
        get() = listOf("Сборка" to build, "Тесты" to tests, "Диагностика" to diagnostics)
            .filter { it.second.isNotBlank() }

    internal val cases: List<Pair<String, Case>>
        get() = listOf("Новая задача" to task, "Контрпример" to counterexample).filter { it.second.configured }

    val labels: List<String> get() = commands.map { it.first } + cases.map { it.first }

    val active: Boolean get() = labels.isNotEmpty()
}
