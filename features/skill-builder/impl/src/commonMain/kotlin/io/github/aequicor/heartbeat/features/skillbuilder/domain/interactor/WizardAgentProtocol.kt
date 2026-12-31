package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AssistantLanguage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.matchesReportInputs
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlinx.serialization.json.JsonObject

/** Only reads, trial work, and draft construction are model-callable. There is no approval command. */
internal object WizardAgentProtocol {

    @Suppress("LongParameterList")
    fun prompt(
        input: Experiment,
        run: ExecutionSnapshot?,
        instruction: String,
        history: String = "",
        observations: String = "",
        trial: ExecutionSnapshot? = null,
        engines: Map<String, String> = mapOf(),
        files: List<PromptAttachment> = listOf(),
        transfers: List<Experiment> = listOf(),
        earlier: List<ExecutionSnapshot> = listOf(),
        setupGoal: String? = null,
        clarifications: List<String> = listOf(),
    ): PromptMessage {
        val context = WizardContext(input, run, trial, earlier, setupGoal, clarifications)
        return PromptMessage(
            body = context.message(instruction, history, observations, engines, files, transfers),
            contract = WizardInstructions.contract,
            format = PromptMessage.Format.Command,
            attachedFiles = files.distinctBy { it.id },
        )
    }

    fun read(
        reply: WizardReply,
        input: Experiment,
        run: ExecutionSnapshot?,
        trial: ExecutionSnapshot? = null,
        earlier: List<ExecutionSnapshot> = listOf(),
    ): String {
        require(reply.kind == WizardKind.Read)
        return WizardContext(input, run, trial, earlier).read(requireNotNull(reply.target))
    }

    fun validate(
        base: Experiment,
        draft: Experiment,
        files: List<PromptAttachment> = listOf(),
        transfers: List<Experiment> = listOf(),
    ): Result<Experiment> = runCatching {
        WizardDraftValidator.validate(base, draft, files, transfers)
    }.rethrowCancellation()

    /** Validate only the command envelope. Authorisation and draft business rules run once, after decoding. */
    fun checkFormat(text: String) {
        val response = WizardJson.decode(text)
        val kind = requireNotNull(response.choice<WizardKind>("kind")) { "Не указан тип ответа." }
        response.checkShape(kind)
        require(!response.textField("message").isNullOrBlank()) { "Ожидался непустой текст message." }
        response.child("changes")?.checkChangeTypes()
        response.changeReasons()
        response.booleanField("append")
        response.booleanField("skipPromptOnly")
        require(response.strings("options").orEmpty().none(String::isBlank)) { "Пустой вариант ответа." }
        response.choice<WizardRun>("run")
        response.textField("applyResult")
        val target = response.textField("target")
        if (kind == WizardKind.Read) require(!target.isNullOrBlank()) { "Не указан источник данных target." }
        response.delegatedTasks()
    }

    /** Plain chat replies may explain or ask a question, but can never produce an action or an edit. */
    fun chatReply(
        text: String,
        input: Experiment,
        files: List<PromptAttachment>,
        transfers: List<Experiment>,
        report: ExecutionSnapshot?,
    ): WizardReply {
        if (!WizardJson.isPlainAnswer(text)) return parse(text, input, files, transfers, report).getOrThrow()
        require(!containsSecrets(text)) { "Ответ содержит секретные данные." }
        return WizardReply(WizardKind.Answer, AssistantLanguage.display(text.trim()), input)
    }

    fun parse(
        text: String,
        input: Experiment,
        files: List<PromptAttachment> = listOf(),
        transfers: List<Experiment> = listOf(),
        report: ExecutionSnapshot? = null,
    ): Result<WizardReply> = runCatching {
        val response = WizardJson.decode(text)
        val kind = requireNotNull(response.choice<WizardKind>("kind")) { "Не указан тип ответа." }
        response.checkShape(kind)
        val message = response.textField("message").orEmpty().trim()
        require(message.isNotEmpty()) { "Агент не объяснил своё предложение." }
        require(!containsSecrets(response.toString())) { "Ответ содержит секретные данные." }
        val append = response.booleanField("append") ?: false
        val draft = response.child("changes")?.let {
            val addingHypotheses = kind == WizardKind.GenerateHypotheses && append
            val next = WizardDraft(input, files, transfers, addingHypotheses).edit(it)
            validate(input, next, files, transfers).getOrThrow()
        } ?: input
        val reasons = response.changeReasons()
        val pending = kind == WizardKind.Proposal
        WizardReply(
            kind = kind, message = AssistantLanguage.display(message, pending), draft = draft,
            reasons = fieldReasons(reasons.mapValues { AssistantLanguage.display(it.value, pending) }),
            options = response.strings("options").orEmpty().map { AssistantLanguage.display(it, pending) },
            run = response.choice<WizardRun>("run") ?: WizardRun.None,
            applyResult = response.textField("applyResult"),
            skipPromptOnly = response.booleanField("skipPromptOnly") ?: false,
            target = response.textField("target"),
            catalogEngine = response.textField("engine"),
            catalogModel = response.textField("model"),
            append = append,
            tasks = response.delegatedTasks(),
        ).checked(input, report)
    }.rethrowCancellation()

    private fun JsonObject.changeReasons(): Map<String, String> {
        val reasons = child("reasons").orEmpty().mapValues { it.value.wizardString() }
        require(reasons.all { (field, reason) -> field.isNotBlank() && reason.isNotBlank() }) {
            "Отсутствует обоснование правки."
        }
        return reasons
    }

    private fun fieldReasons(reasons: Map<String, String>): Map<String, String> = buildMap {
        val profiles = listOf(
            "engine", "model", "effort", "executionMode", "executionOptions", "writeInProject",
            "assistant", "generation", "assessment", "criteriaAgent", "preparation",
        )
        val attachments = listOf(
            "promptDetails", "expectedDetails", "hypothesisDetails", "criteriaDetails",
            "preparationDetails", "evaluatorDetails",
        )
        reasons["profiles"]?.let { reason -> profiles.forEach { put(it, reason) } }
        reasons["attachments"]?.let { reason -> attachments.forEach { put(it, reason) } }
        putAll(reasons)
        remove("hypothesesPerGeneration")?.let { put("limit", it) }
    }

    private fun JsonObject.delegatedTasks(): List<DelegatedTask> {
        val tasks = arrayField("tasks")?.map { item ->
            if (item is JsonObject) {
                item.allowOnly("task", "effort")
                DelegatedTask(item.textField("task").orEmpty().trim(), item.textField("effort").orEmpty().trim())
            } else DelegatedTask(item.wizardString().trim())
        } ?: return listOf()
        require(tasks.isNotEmpty() && tasks.none { it.task.isBlank() }) {
            "Перечислите разные непустые задания для субагентов."
        }
        return tasks
    }

    private fun JsonObject.checkShape(kind: WizardKind) {
        when (kind) {
            WizardKind.Answer -> allowOnly("kind", "message")
            WizardKind.Delegate -> allowOnly("kind", "message", "tasks", "target")
            WizardKind.Question -> allowOnly("kind", "message", "options")
            WizardKind.Read -> if (textField("target")?.startsWith("models:") == true) {
                allowOnly("kind", "message", "target", "engine", "model")
                textField("engine")
                textField("model")
            } else allowOnly("kind", "message", "target")
            WizardKind.GenerateHypotheses, WizardKind.GenerateCriteria ->
                allowOnly("kind", "message", "append", "changes", "reasons")
            WizardKind.Trial -> allowOnly("kind", "message", "changes", "reasons", "skipPromptOnly")
            WizardKind.Proposal -> allowOnly(
                "kind", "message", "changes", "reasons", "run", "applyResult", "skipPromptOnly",
            )
        }
    }

    private fun WizardReply.checked(input: Experiment, report: ExecutionSnapshot?): WizardReply {
        if (kind == WizardKind.Read) require(!target.isNullOrBlank()) { "Не указан источник данных." }
        require(tasks.distinct().size == tasks.size) { "Перечислите разные непустые задания для субагентов." }
        if (kind == WizardKind.Question) {
            require(options.none(String::isBlank) && options.distinct().size == options.size) {
                "Варианты ответа не должны быть пустыми или повторяться."
            }
        }
        if (applyResult != null) {
            require(applyResult.isNotBlank() && (run == WizardRun.Publish || run == WizardRun.None)) {
                "Для записи настроек нужен конкретный проверенный результат."
            }
            if (run == WizardRun.None) {
                require(draft == input && report != null && report.matchesReportInputs(input)) {
                    "Применить вариант основного отчёта можно только без изменения условий проверки."
                }
                val result = report.results.singleOrNull { it.id == applyResult }
                require(result != null && report.applicableVariant(result) != null) {
                    "В основном отчёте нет доступных для применения настроек этого повтора."
                }
            }
        }
        if (skipPromptOnly) {
            require(kind == WizardKind.Trial || run == WizardRun.Start || run == WizardRun.Publish) {
                "Пропуск гипотез относится только к запрашиваемой серии."
            }
        }
        return this
    }
}
