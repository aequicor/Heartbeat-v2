package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

internal fun Experiment.versionsOf(id: String): List<Hypothesis> =
    hypotheses.singleOrNull { it.id == id }?.versionsIn(this).orEmpty()

internal fun Experiment.nextVersion(id: String): Int =
    maxOf(versionsOf(id).firstOrNull()?.version ?: 0, drafts[id]?.version ?: 0) + 1

internal fun Experiment.selectVersion(id: String, version: Int): Experiment {
    val target = versionsOf(id).single { it.version == version }
    return saveVersion(target)
}

internal fun Experiment.saveVersion(value: Hypothesis): Experiment {
    val card = hypotheses.singleOrNull { it.id == value.id }
        ?: return copy(hypotheses = hypotheses + value)
    val selected = value.copy(selected = card.selected, throughRepeatLimit = card.throughRepeatLimit, draft = null)
    val others = versionsOf(card.id).filter { it.version != selected.version }
    return copy(
        hypotheses = hypotheses.map { if (it.id == card.id) selected else it },
        versionHistory = versionHistory + (card.id to others),
    )
}

/** Preserve the source card when an agent proposes edits, including edits based on a historic version. */
internal fun Experiment.versionEditsFrom(base: Experiment): Experiment {
    var result = copy(versionHistory = base.versionHistory.filterKeys { key -> hypotheses.any { it.id == key } })
    val originals = base.hypotheses.associateBy { it.id }
    for (card in hypotheses.filter { it.id in originals }) {
        val old = originals.getValue(card.id)
        val versions = old.versionsIn(base)
        val source = versions.firstOrNull { it.version == card.version } ?: old
        val configured = source.copy(selected = card.selected, throughRepeatLimit = card.throughRepeatLimit)
        if (configured == card && old.version == card.version) continue
        val next = if (configured == card) card else card.copy(
            version = base.nextVersion(card.id),
            parentVersion = if (card.version > versions.first().version) {
                card.parentVersion ?: source.version
            } else source.version,
            refinedAfter = null,
        )
        result = result.copy(
            hypotheses = result.hypotheses.map { if (it.id == card.id) next else it },
            versionHistory = result.versionHistory +
                (card.id to versions.filter { it.version != next.version }),
        )
    }
    return result
}

internal fun Experiment.withRunVersions(snapshot: ExecutionSnapshot): Experiment {
    var next = this
    for (variant in snapshot.results.mapNotNull { it.variant }) {
        val versions = next.versionsOf(variant.id)
        if (versions.isNotEmpty() && variant.version > versions.first().version) next = next.saveVersion(variant)
    }
    return next
}

internal fun Rubric.sameCriteria(other: Rubric): Boolean =
    criteria.size == other.criteria.size && criteria.zip(other.criteria).all { (left, right) ->
        left.copy(id = right.id, generatedByAgent = right.generatedByAgent) == right
    }

internal fun Hypothesis.follows(previous: Hypothesis): Boolean =
    id == previous.id && version > previous.version &&
        (refinedAfter == previous.version || refinedAfter == null && version == previous.version + 1)
