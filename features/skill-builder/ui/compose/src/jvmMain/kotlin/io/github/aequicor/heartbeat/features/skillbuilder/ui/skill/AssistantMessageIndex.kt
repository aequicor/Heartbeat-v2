package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantMessage

/** The transcript and its footers use the same branch boundaries and original messages. */
internal class AssistantMessageIndex(source: List<AssistantMessage>) {
    val groups = groupMessages(source)
    val messages = source.associateBy { it.id }
    val branchIds = buildMap {
        for (group in groups) {
            val first = group.first()
            if (first.rejected) put(first.rejectedBranchId, first.id)
        }
    }
}

internal val AssistantMessage.rejectedBranchId: String get() = "rejected-branch-$id"
