package io.github.aequicor.heartbeat.features.acp.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class AcpProcessEnvironmentTest {

    private val desktop = mapOf(
        "CODEX_WINDOWS_REGISTERED_CORE" to "1",
        "Codex_Windows_Sandbox_Package_Family" to "OpenAI.Codex_example",
        "CODEX_PERMISSION_PROFILE" to "workspace",
        "CODEX_SANDBOX_NETWORK_DISABLED" to "1",
        "CODEX_CONFIG" to """{"features":{"shell_tool":false}}""",
        "Path" to "tools",
    )

    @Test
    fun standaloneCodexDoesNotClaimTheParentDesktopRegistration() {
        for (command in listOf("codex-acp", """C:\Tools\CODEX-ACP.CMD""", "C:/Tools/codex-acp.exe")) {
            val child = desktop.toMutableMap()
            prepareWindowsAcpEnvironment(command, child, mapOf("PATH" to "other"))
            assertEquals(desktop.filterKeys { !it.startsWith("CODEX_WINDOWS_", true) } + ("Path" to "other"), child)
            assertFalse("PATH" in child)
        }
    }

    @Test
    fun explicitAdapterSettingsTakePrecedence() {
        val child = desktop.toMutableMap()
        val configured = mapOf("CODEX_WINDOWS_REGISTERED_CORE" to "1", "CODEX_WINDOWS_SANDBOX_PACKAGE_FAMILY" to "own")
        prepareWindowsAcpEnvironment("codex-acp", child, configured)
        assertEquals("own", child["CODEX_WINDOWS_SANDBOX_PACKAGE_FAMILY"])
        assertEquals("1", child["CODEX_WINDOWS_REGISTERED_CORE"])
    }

    @Test
    fun otherClientsKeepTheirEnvironment() {
        for (command in listOf("dsh", "codex.exe", "custom-codex-acp.cmd")) {
            val child = desktop.toMutableMap()
            prepareWindowsAcpEnvironment(command, child, emptyMap())
            assertEquals(desktop, child)
        }
    }
}
