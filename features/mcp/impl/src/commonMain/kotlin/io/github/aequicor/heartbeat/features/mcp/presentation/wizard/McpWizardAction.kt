package io.github.aequicor.heartbeat.features.mcp.presentation.wizard

import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettings
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchApproval
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchDetails.Prefix

public sealed interface McpWizardAction {

    public data object Load : McpWizardAction
    public data class Search(val value: String) : McpWizardAction
    public data object New : McpWizardAction
    public data class Open(val id: String) : McpWizardAction
    public data object Close : McpWizardAction
    public data class Name(val value: String) : McpWizardAction
    public data class Endpoint(val value: String) : McpWizardAction
    public data class LocalAddresses(val value: Boolean) : McpWizardAction
    public data class Transport(val value: McpConnectionSettings.Transport) : McpWizardAction
    public data class Duration(val value: McpConnectionSettings.Duration) : McpWizardAction
    public data object AddHeader : McpWizardAction
    public data class HeaderName(val index: Int, val value: String) : McpWizardAction
    public class HeaderValue(val index: Int, val value: String) : McpWizardAction
    public data class DeleteHeader(val index: Int) : McpWizardAction
    public data object Verify : McpWizardAction
    public data object Authorize : McpWizardAction
    public data object CancelCheck : McpWizardAction
    public data class SelectStep(val step: McpWizardState.Step) : McpWizardAction
    public data object Next : McpWizardAction
    public data object Back : McpWizardAction
    public data class SetProject(val id: String, val selected: Boolean) : McpWizardAction
    public data class SelectToolProject(val id: String) : McpWizardAction
    public data class ToolMode(val name: String, val mode: McpConnectionSettings.Mode) : McpWizardAction
    public data object Save : McpWizardAction
    public data object Revoke : McpWizardAction
    public data object RefreshEngines : McpWizardAction
    public data class EngineSelected(val id: String, val selected: Boolean) : McpWizardAction
    public data class AgentPrefix(val value: Prefix) : McpWizardAction
    public data class AgentManualPath(val enabled: Boolean) : McpWizardAction
    public class AgentExecutable(val value: String) : McpWizardAction
    public class AgentTarget(val value: String) : McpWizardAction
    public class AgentArguments(val value: String) : McpWizardAction
    public data object AddVariable : McpWizardAction
    public data class VariableName(val index: Int, val value: String) : McpWizardAction
    public class VariableValue(val index: Int, val value: String) : McpWizardAction
    public data class DeleteVariable(val index: Int) : McpWizardAction
    public data object PrepareAgent : McpWizardAction
    public data object DeclineAgent : McpWizardAction
    public class ApproveAgent(val approval: McpDelegatedLaunchApproval) : McpWizardAction
}
