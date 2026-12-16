package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.model.RequestPermissionOutcome
import com.agentclientprotocol.model.RequestPermissionResponse
import com.agentclientprotocol.rpc.ACPJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

internal data class PermissionReply(
    val outcome: RequestPermissionOutcome,
    val answers: Map<String, String> = mapOf(),
) {

    fun toJson(): JsonObject {
        val response = RequestPermissionResponse(outcome)
        val standard = ACPJson.encodeToJsonElement(RequestPermissionResponse.serializer(), response).jsonObject
        if (answers.isEmpty()) return standard
        return JsonObject(standard + ("answers" to JsonObject(answers.mapValues { JsonPrimitive(it.value) })))
    }
}
