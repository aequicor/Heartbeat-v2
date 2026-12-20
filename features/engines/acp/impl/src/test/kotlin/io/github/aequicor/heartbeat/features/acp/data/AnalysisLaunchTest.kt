package io.github.aequicor.heartbeat.features.acp.data

import io.github.aequicor.heartbeat.features.acp.api.AcpProviderFactory.Launch
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class AnalysisLaunchTest {

    @Test
    fun codexOverridesBothFormsOfShellSettingsWithoutChangingTheWorker() {
        val settings = """{"features.shell_tool":true,"features":{"unified_exec":true,"other":true},"model":"ok"}"""
        val engine = Launch(listOf("C:\\Apps\\codex-acp.cmd"), mapOf("CODEX_CONFIG" to settings, "KEEP" to "value"))
        val chat = engine.forAnalysis(Path.of("."))
        val config = Json.parseToJsonElement(chat.environment.getValue("CODEX_CONFIG")).jsonObject
        assertFalse("features.shell_tool" in config)
        val flags = config.getValue("features").jsonObject
        for (name in listOf("shell_tool", "unified_exec", "multi_agent", "js_repl")) {
            assertEquals("false", flags.getValue(name).toString())
        }
        assertEquals("true", flags.getValue("other").toString())
        assertEquals("\"read-only\"", config.getValue("sandbox_mode").toString())
        assertEquals("\"ok\"", config.getValue("model").toString())
        assertEquals("value", chat.environment["KEEP"])
        assertEquals(settings, engine.environment["CODEX_CONFIG"])
    }

    @Test
    fun noUnrestrictedFallbackForUnknownAdaptersOrBrokenConfiguration() {
        assertFailsWith<IllegalStateException> { Launch(listOf("custom"), emptyMap()).forAnalysis(Path.of(".")) }
        assertFailsWith<IllegalStateException> {
            Launch(listOf("codex-acp"), mapOf("CODEX_CONFIG" to "bad")).forAnalysis(Path.of("."))
        }
    }
}
