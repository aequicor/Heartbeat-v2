package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.PendingPermission
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets

internal fun PendingPermission.toRequest(session: Session): AgentRequest {
    val choices = options.filter { it.kind == "reject_once" }.associate { it.id to "Отклонить" }
        .ifEmpty { mapOf("cancel" to "Отклонить") }
    val offered = options.singleOrNull { it.kind == "allow_once" }
    val path = tool?.inputPath?.redactSecrets()
    return AgentRequest(
        session.key.id, requestId, description.redactSecrets(), choices, permission = true,
        command = tool?.command?.redactSecrets(),
        workingDirectory = tool?.workingDirectory?.redactSecrets(),
        approvalOffered = offered != null,
        allowOnce = offered?.id?.takeIf { it !in choices },
        readPath = path,
    )
}

internal fun AgentRequest.accepts(option: String): Boolean = option in options || option == allowOnce
