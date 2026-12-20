package io.github.aequicor.heartbeat.features.acp.data

import io.github.aequicor.heartbeat.features.acp.api.AcpProviderFactory
import java.nio.file.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** Restrictions apply to a private process before it opens a session, including after a reconnect. */
internal fun AcpProviderFactory.Launch.forAnalysis(directory: Path): AcpProviderFactory.Launch {
    val program = command.first().replace('\\', '/').substringAfterLast('/').lowercase()
        .removeSuffix(".cmd").removeSuffix(".exe").removeSuffix(".bat")
    return when (program) {
        "codex-acp" -> forCodexAnalysis()
        "dsh" -> forDshAnalysis(directory)
        else -> error("Этот движок не поддерживает диалог без терминала. Выберите Codex или DeepSeek.")
    }
}

private const val CodexConfig = "CODEX_CONFIG"

private fun AcpProviderFactory.Launch.forCodexAnalysis(): AcpProviderFactory.Launch {
    val configured = environment.entries.singleOrNull { it.key.equals(CodexConfig, ignoreCase = true) }?.value
        ?: System.getenv(CodexConfig)
    val config = if (configured.isNullOrBlank()) emptyMap() else runCatching {
        Json.parseToJsonElement(configured).jsonObject
    }.getOrNull() ?: error("Некорректная конфигурация Codex для диалога.")
    val disabled = setOf(
        "shell_tool", "unified_exec", "shell_snapshot", "shell_snapshot_v2", "js_repl",
        "multi_agent", "multi_agent_v2", "apps",
    )
    val features = config["features"]?.jsonObject.orEmpty() + disabled.associateWith { JsonPrimitive(false) }
    val safe = (config - disabled.map { "features.$it" }) +
        mapOf(
            "features" to JsonObject(features),
            "sandbox_mode" to JsonPrimitive("read-only"),
            "approval_policy" to JsonPrimitive("never"),
            "web_search" to JsonPrimitive("disabled"),
        )
    val other = environment.filterKeys { !it.equals(CodexConfig, ignoreCase = true) }
    return copy(environment = other + (CodexConfig to JsonObject(safe).toString()))
}
