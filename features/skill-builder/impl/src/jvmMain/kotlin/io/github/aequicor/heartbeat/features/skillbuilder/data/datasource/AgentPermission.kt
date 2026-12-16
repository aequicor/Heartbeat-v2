package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.PendingPermission
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets

private val ModeChanges = setOf("proceed_once_and_switch_to_default", "restore_previous")

internal fun PendingPermission.toRequest(session: Session): AgentRequest {
    // ACP sends back only the ID. A conflicting ID cannot safely represent either decision.
    val unique = options.distinct().groupBy { it.id }.values.mapNotNull { it.singleOrNull() }
        .filter { it.id.isNotBlank() }
    val choices = unique.filter { it.kind == "reject_once" }.associate { it.id to "Отклонить" }
        .ifEmpty { mapOf("cancel" to "Отклонить") }
    // Qwen also marks its mode switch as allow_once. Never let ordering choose the scope of consent.
    val plain = unique.filter { it.kind == "allow_once" && it.id !in ModeChanges }
    val offered = plain.singleOrNull { it.id == "proceed_once" } ?: plain.singleOrNull()
    val path = tool?.inputPath?.redactSecrets()
    return AgentRequest(
        session.key.id, requestId, description.redactSecrets(), choices, permission = true,
        command = tool?.command?.redactSecrets(),
        workingDirectory = tool?.workingDirectory?.redactSecrets(),
        approvalOffered = options.any { it.kind == "allow_once" },
        allowOnce = offered?.id?.takeIf { it !in choices },
        readPath = path,
    )
}

internal fun AgentRequest.accepts(option: String): Boolean = option in options || option == allowOnce
