package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardReply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AssistantLanguage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.GenerationPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantReport
import kotlinx.serialization.Serializable

@Serializable
internal data class AssistantThread(
    val messages: List<AssistantMessage> = listOf(),
    val pending: AssistantPlan? = null,
    val discussion: Discussion? = null,
    val reports: Map<String, AssistantReport> = mapOf(),
    val unsent: AssistantMessage? = null,
    val generation: Generation? = null,
    val setup: AssistantSetup? = null,
) {

    @Serializable
    data class Generation(
        val base: Experiment,
        val step: WizardReply,
        val preparation: GenerationPreparation,
        val firstMessage: Int,
    ) {
        companion object {
            const val Resume = "Продолжить создание гипотез"
        }
    }

    /** A strategy question pauses the same branch, including work already performed before it. */
    @Serializable
    data class Discussion(
        val firstMessage: Int,
        val draft: Experiment,
        val trialId: String?,
        val skipped: Boolean,
        val reasons: Map<String, String>,
    )

    val context: List<AssistantMessage> get() = messages.filterNot { it.rejected }

    // Keep historical file contents out of future model prompts and language normalization.
    val visibleMessages: List<AssistantMessage> get() = messages.map { item ->
        if (item.appliedDiff.isEmpty()) item else item.copy(text = item.text + "\n\n" + item.appliedDiff)
    } + listOfNotNull(generation?.let {
        AssistantMessage(
            id = "generation-${it.base.id}",
            text = "Подготовка завершена. Создание гипотез можно продолжить.",
            options = listOf(Generation.Resume),
        )
    })

    /** Older versions appended every failed send to history and resent all of its files on every turn. */
    fun recoverUnansweredFiles(): AssistantThread {
        val tail = messages.takeLastWhile { it.user && !it.rejected }
        if (generation != null || tail.none { it.files.isNotEmpty() }) return this
        val draft = tail.last().copy(
            text = tail.map { it.text }.filter(String::isNotBlank).joinToString("\n"),
            files = tail.flatMap { it.files }.distinctBy { it.id },
        )
        return copy(messages = messages.dropLast(tail.size), unsent = draft)
    }

    /** A chat profile may be changed in Settings while an unrelated proposal is being reviewed. */
    fun withCurrentProfile(input: Experiment): AssistantThread {
        val plan = pending
        val updated = if (plan != null && plan.base.assistant != input.assistant) {
            check(plan.base.assistant == plan.reply.draft.assistant) {
                "Профиль агента эксперимента изменился. Отклоните старое предложение и повторите запрос."
            }
            plan.copy(
                base = plan.base.copy(assistant = input.assistant),
                reply = plan.reply.copy(draft = plan.reply.draft.copy(assistant = input.assistant)),
            )
        } else plan
        val paused = discussion?.let { it.copy(draft = it.draft.copy(assistant = input.assistant)) }
        return copy(pending = updated, discussion = paused)
    }

    fun reject(plan: AssistantPlan): AssistantThread {
        val history = messages.mapIndexed { index, item ->
            if (index <= plan.firstMessage) item else item.copy(rejected = true, options = listOf())
        }
        val archive = plan.view.changes.joinToString("\n\n") {
            it.title + "\n" + it.before + " → " + it.after
        }
        val result = listOfNotNull(archive, plan.view.evidence).joinToString("\n\n")
        return AssistantThread(
            history + AssistantMessage(text = result, rejected = true), reports = reports, unsent = unsent,
        )
    }

    fun complete(message: AssistantMessage, run: ExecutionSnapshot? = null): AssistantThread {
        val receipt = message.copy(appliedDiff = pending?.view?.appliedDiff().orEmpty())
        val sources = pending?.let { AssistantSources(it.base.id) }
        sources?.capture(run)
        val confirmation = if (run == null || sources == null) receipt else sources.cite(receipt)
        return AssistantThread(messages + confirmation, reports = reports + sources?.reports.orEmpty(), unsent = unsent)
    }
}

/** These settings do not invalidate past runs, but a stale proposal must never overwrite them. */
internal fun Experiment.sameProposalInputs(other: Experiment): Boolean =
    sameInputs(other) && assistant == other.assistant && breakpoints == other.breakpoints

/** Archive only the reviewed display values. The editor and executable proposal are transient. */
internal fun AssistantProposal.appliedDiff(): String = changes
    .filter { !it.action || it.id == "apply" }
    .joinToString("\n\n") { change ->
        val lines = Hypothesis.diff(change.before, change.after).joinToString("\n") { (sign, line) ->
            "$sign " + line.removeSuffix("\n").removeSuffix("\r")
        }
        val title = change.title.replace('\n', ' ')
        "```diff\n  $title\n$lines\n```"
    }.redactSecrets()

/** Only prose is translated. Never rewrite a user's text, report evidence, or executable edits. */
internal fun AssistantThread.restoreLanguage(): AssistantThread {
    val view = pending?.view
    val visible = messages.map { message ->
        if (message.user || message.rejected) message else message.copy(
            text = AssistantLanguage.display(message.text, pending = message.text == view?.summary),
            options = message.options.map { AssistantLanguage.display(it) },
            activity = message.activity.map { event ->
                if (event.kind == "tool") event.copy(title = AssistantLanguage.activity(event.title)) else event
            },
        )
    }
    val updated = if (pending == null || view == null) null else pending.copy(
        view = view.copy(
            summary = AssistantLanguage.display(view.summary, pending = true),
            changes = view.changes.map { it.copy(reason = AssistantLanguage.display(it.reason, pending = true)) },
        ),
        reply = pending.reply.copy(
            message = AssistantLanguage.display(pending.reply.message, pending = true),
            reasons = pending.reply.reasons.mapValues { AssistantLanguage.display(it.value, pending = true) },
        ),
    )
    return copy(messages = visible, pending = updated)
}
