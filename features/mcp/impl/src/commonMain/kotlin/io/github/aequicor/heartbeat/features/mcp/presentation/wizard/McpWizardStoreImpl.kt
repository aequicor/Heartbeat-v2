package io.github.aequicor.heartbeat.features.mcp.presentation.wizard

import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionCheck
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettings
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettingsService
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedConnections
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchApproval
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchDetails
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchDraft
import io.github.aequicor.heartbeat.features.mcp.api.McpHttpConnectionDraft
import io.github.aequicor.heartbeat.features.mcp.api.McpProjectCatalog
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardState.Editor
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardState.Step
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

internal class McpWizardStoreImpl(
    private val settings: McpConnectionSettingsService,
    private val projects: McpProjectCatalog,
    private val dispatcher: CoroutineDispatcher,
    private val defaultDispatcher: CoroutineDispatcher,
    private val delegated: McpDelegatedConnections,
) : McpWizardStore {

    private val mutable = MutableStateFlow(McpWizardState())
    override val state = mutable.asStateFlow()
    private var verificationJob: Job? = null
    private var baseline: Editor? = null

    @Throwable(CancellationException::class)
    override suspend fun dispatch(action: McpWizardAction): Unit = withContext(dispatcher) {
        when (action) {
            McpWizardAction.Load -> load()
            is McpWizardAction.Search -> mutable.value = mutable.value.copy(search = action.value)
            McpWizardAction.New -> open(Editor(settings.newId()))
            is McpWizardAction.Open -> {
                val saved = mutable.value.connections.firstOrNull { it.id == action.id }
                if (saved != null) {
                    open(saved.editor())
                    if (saved.transport == McpConnectionSettings.Transport.Agent) refreshEngines()
                }
            }
            McpWizardAction.Close -> close()
            is McpWizardAction.Name -> edit { it.copy(name = action.value, message = null, agent = it.agent.copy(approval = null)) }
            is McpWizardAction.Duration -> edit { it.copy(duration = action.value) }
            is McpWizardAction.Endpoint -> invalidate { it.copy(endpoint = action.value) }
            is McpWizardAction.LocalAddresses -> invalidate { it.copy(allowLocalAddresses = action.value) }
            is McpWizardAction.Transport -> {
                if (action.value == McpConnectionSettings.Transport.Stdio &&
                    mutable.value.editor?.localSandboxAvailable != true
                ) return@withContext
                invalidate { it.copy(transport = action.value) }
                if (action.value == McpConnectionSettings.Transport.Agent) refreshEngines()
            }
            McpWizardAction.AddHeader -> invalidate { it.copy(headers = it.headers + McpWizardState.Header("", "")) }
            is McpWizardAction.HeaderName -> header(action.index) { McpWizardState.Header(action.value, if (it.name == action.value) it.value else "") }
            is McpWizardAction.HeaderValue -> header(action.index) { McpWizardState.Header(it.name, action.value) }
            is McpWizardAction.DeleteHeader -> invalidate { editor -> editor.copy(headers = editor.headers.filterIndexed { index, _ -> index != action.index }) }
            McpWizardAction.Verify -> verify(authorize = false)
            McpWizardAction.Authorize -> verify(authorize = true)
            McpWizardAction.CancelCheck -> invalidate { it }
            McpWizardAction.Back -> edit { it.copy(step = if (it.step == Step.Tools) Step.Projects else Step.Connection) }
            is McpWizardAction.SelectStep -> selectStep(action.step)
            McpWizardAction.Next -> advance()
            is McpWizardAction.SetProject -> edit { editor ->
                val selected = if (action.selected) editor.selectedProjects + action.id else editor.selectedProjects - action.id
                editor.copy(selectedProjects = selected)
            }
            is McpWizardAction.SelectToolProject -> edit { it.copy(toolProject = action.id) }
            is McpWizardAction.ToolMode -> toolMode(action)
            McpWizardAction.Save -> save()
            McpWizardAction.Revoke -> revoke()
            McpWizardAction.RefreshEngines -> refreshEngines()
            is McpWizardAction.EngineSelected -> editAgent { agent ->
                val selected = if (action.selected) agent.selectedEngines + action.id else agent.selectedEngines - action.id
                agent.copy(selectedEngines = selected)
            }
            is McpWizardAction.AgentPrefix -> editAgent { it.copy(prefix = action.value, executable = "", target = "", manualPath = false) }
            is McpWizardAction.AgentManualPath -> editAgent { it.copy(manualPath = action.enabled) }
            is McpWizardAction.AgentExecutable -> editAgent { it.copy(executable = action.value) }
            is McpWizardAction.AgentTarget -> editAgent { it.copy(target = action.value) }
            is McpWizardAction.AgentArguments -> editAgent { it.copy(arguments = action.value) }
            McpWizardAction.AddVariable -> editAgent { it.copy(environment = it.environment + McpWizardState.Header("", "")) }
            is McpWizardAction.VariableName -> updateVariable(action.index) {
                McpWizardState.Header(action.value, if (it.name == action.value) it.value else "")
            }
            is McpWizardAction.VariableValue -> updateVariable(action.index) { McpWizardState.Header(it.name, action.value) }
            is McpWizardAction.DeleteVariable -> editAgent { agent ->
                agent.copy(environment = agent.environment.filterIndexed { index, _ -> index != action.index })
            }
            McpWizardAction.PrepareAgent -> prepareAgent()
            McpWizardAction.DeclineAgent -> editAgent { it }
            is McpWizardAction.ApproveAgent -> approveAgent(action.approval)
        }
    }

    private suspend fun load() {
        mutable.value = mutable.value.copy(loading = true, message = null)
        val result = withContext(defaultDispatcher) { settings.list() }
        mutable.value = mutable.value.copy(
            loading = false, connections = result.getOrDefault(mutable.value.connections),
            message = result.exceptionOrNull()?.message,
        )
    }

    private fun open(editor: Editor) {
        if (mutable.value.editor?.saving == true) return
        verificationJob?.cancel()
        baseline = editor.takeIf { it.saved != null }
        mutable.value = mutable.value.copy(editor = editor)
    }

    private fun close() {
        if (mutable.value.editor?.saving == true) return
        verificationJob?.cancel()
        mutable.value = mutable.value.copy(editor = null)
    }

    private fun edit(transform: (Editor) -> Editor) {
        val editor = mutable.value.editor ?: return
        if (!editor.saving) {
            val updated = transform(editor)
            mutable.value = mutable.value.copy(editor = updated.copy(dirty = baseline?.let { updated.changedFrom(it) } == true))
        }
    }

    private fun Editor.changedFrom(original: Editor): Boolean =
        name != original.name || endpoint != original.endpoint || allowLocalAddresses != original.allowLocalAddresses ||
            headers != original.headers || duration != original.duration || transport != original.transport ||
            selectedProjects != original.selectedProjects ||
            selectedProjects.any { id ->
                tools[id].orEmpty().map { Triple(it.name, it.fingerprint, it.mode) } !=
                    original.tools[id].orEmpty().map { Triple(it.name, it.fingerprint, it.mode) }
            } || agent.selectedEngines != original.agent.selectedEngines || agent.prefix != original.agent.prefix ||
            agent.executable != original.agent.executable || agent.manualPath != original.agent.manualPath ||
            agent.target != original.agent.target || agent.arguments != original.agent.arguments ||
            agent.environment != original.agent.environment

    private fun invalidate(transform: (Editor) -> Editor) {
        verificationJob?.cancel()
        edit {
            val edited = transform(it)
            edited.copy(step = Step.Connection, checking = false, message = null, verification = null, agent = edited.agent.copy(approval = null))
        }
    }

    private fun header(index: Int, transform: (McpWizardState.Header) -> McpWizardState.Header) =
        invalidate { editor -> editor.copy(headers = editor.headers.mapIndexed { position, row -> if (index == position) transform(row) else row }) }

    private suspend fun verify(authorize: Boolean) = coroutineScope {
        val editor = mutable.value.editor ?: return@coroutineScope
        if (editor.checking || editor.saving || editor.transport != McpConnectionSettings.Transport.Http) return@coroutineScope
        if (editor.name.isBlank() || editor.endpoint.isBlank()) {
            edit { it.copy(message = "Введите название и адрес сервера") }
            return@coroutineScope
        }
        val authorization = editor.verification as? McpConnectionCheck.Outcome.AuthorizationRequired
        if (authorize && authorization == null) return@coroutineScope
        edit { it.copy(checking = true, message = null, verification = null) }
        val job = launch {
            val result = withContext(defaultDispatcher) {
                if (authorization != null && authorize) settings.authorize(authorization.check) else settings.verify(
                    McpHttpConnectionDraft(
                        editor.id, editor.saved?.revision, editor.endpoint, editor.allowLocalAddresses,
                        editor.headers.map { McpHttpConnectionDraft.Header(it.name.trim(), it.value) },
                    ),
                )
            }
            edit { it.copy(checking = false, verification = result.getOrNull(), message = result.exceptionOrNull()?.message) }
        }
        verificationJob = job
        job.join()
    }

    private suspend fun selectStep(step: Step) {
        val editor = mutable.value.editor ?: return
        if (editor.saved == null || editor.saving || editor.checking || editor.step == step) return
        if (step != Step.Connection && editor.transport != McpConnectionSettings.Transport.Agent) {
            val options = withContext(defaultDispatcher) { projects.activeProjects() }
            if (mutable.value.editor !== editor) return
            if (options.isSuccess) {
                mutable.value = mutable.value.copy(projects = options.getOrThrow().map { McpWizardState.Project(it.id, it.title) })
            }
            val availableTools = editor.tools.values.firstOrNull { it.isNotEmpty() }.orEmpty()
            val tools = editor.selectedProjects.fold(editor.tools) { result, id ->
                if (id in result) result else result + (id to availableTools.map {
                    McpConnectionSettings.ToolPermission(it.name, it.fingerprint, McpConnectionSettings.Mode.Denied)
                })
            }
            edit {
                it.copy(
                    step = step, projectsUnavailable = options.isFailure, tools = tools,
                    toolProject = it.toolProject?.takeIf(it.selectedProjects::contains) ?: it.selectedProjects.firstOrNull(),
                    message = if (options.isFailure) "Не удалось загрузить проекты" else null,
                )
            }
        } else {
            edit { it.copy(step = step, message = null) }
        }
    }

    private suspend fun advance() {
        val editor = mutable.value.editor ?: return
        if (editor.checking || editor.saving || editor.name.isBlank()) return
        if (editor.transport == McpConnectionSettings.Transport.Agent) {
            if (editor.saved != null) edit {
                it.copy(step = when (it.step) {
                    Step.Connection -> Step.Projects
                    Step.Projects -> Step.Tools
                    Step.Tools -> Step.Tools
                })
            }
            return
        }
        val checked = editor.verification as? McpConnectionCheck.Outcome.Verified
        if (checked == null && editor.saved == null) return
        when (editor.step) {
            Step.Connection -> {
                val options = withContext(defaultDispatcher) { projects.activeProjects() }
                if (mutable.value.editor !== editor) return
                val available = options.getOrDefault(emptyList()).map { McpWizardState.Project(it.id, it.title) }
                mutable.value = mutable.value.copy(projects = available)
                edit {
                    it.copy(
                        step = Step.Projects,
                        projectsUnavailable = options.isFailure,
                        selectedProjects = it.selectedProjects,
                        message = null,
                    )
                }
            }
            Step.Projects -> {
                if (editor.projectsUnavailable) return
                if (checked == null && editor.selectedProjects.any { it !in editor.tools }) {
                    verify(authorize = false)
                    val result = mutable.value.editor?.verification
                    if (result is McpConnectionCheck.Outcome.Verified) advance()
                    else if (result is McpConnectionCheck.Outcome.AuthorizationRequired) edit { it.copy(step = Step.Connection) }
                    return
                }
                val map = editor.selectedProjects.associateWith { id ->
                    val previous = editor.tools[id].orEmpty().associateBy { it.name }
                    (checked?.tools ?: previous.values.map { McpConnectionCheck.Tool(it.name, "", it.fingerprint) }).map { tool ->
                        val mode = previous[tool.name]?.takeIf { it.fingerprint == tool.fingerprint }?.mode
                            ?: McpConnectionSettings.Mode.Denied
                        McpConnectionSettings.ToolPermission(tool.name, tool.fingerprint, mode)
                    }
                }
                edit { it.copy(step = Step.Tools, tools = it.tools + map, toolProject = it.toolProject?.takeIf(map::containsKey) ?: map.keys.firstOrNull()) }
            }
            Step.Tools -> Unit
        }
    }

    private fun toolMode(action: McpWizardAction.ToolMode) = edit { editor ->
        val id = editor.toolProject ?: return@edit editor
        val tools = editor.tools[id].orEmpty().map { permission ->
            if (permission.name == action.name) McpConnectionSettings.ToolPermission(permission.name, permission.fingerprint, action.mode)
            else permission
        }
        editor.copy(tools = editor.tools + (id to tools))
    }

    private suspend fun save() {
        val editor = mutable.value.editor ?: return
        if (editor.saving) return
        if (editor.transport == McpConnectionSettings.Transport.Agent) {
            prepareAgent()
            return
        }
        if (editor.saved == null && editor.step != Step.Tools) return
        if (editor.verification !is McpConnectionCheck.Outcome.Verified) {
            verify(authorize = false)
        }
        val current = mutable.value.editor ?: return
        val verified = current.verification as? McpConnectionCheck.Outcome.Verified
        if (verified == null) {
            if (current.verification is McpConnectionCheck.Outcome.AuthorizationRequired) edit { it.copy(step = Step.Connection) }
            return
        }
        edit { it.copy(saving = true, message = null) }
        val result = withContext(defaultDispatcher) {
            settings.save(
                verified.check, current.name, McpConnectionSettings.Duration.Unlimited,
                current.selectedProjects.map { id ->
                    val previous = current.tools[id].orEmpty().associateBy { it.name }
                    val permissions = verified.tools.map { tool ->
                        val mode = previous[tool.name]?.takeIf { it.fingerprint == tool.fingerprint }?.mode
                            ?: McpConnectionSettings.Mode.Denied
                        McpConnectionSettings.ToolPermission(tool.name, tool.fingerprint, mode)
                    }
                    McpConnectionSettings.ProjectAccess(id, permissions)
                },
                renewExpiredAccess = current.saved?.expiresAtEpochMillis?.let { it <= Clock.System.now().toEpochMilliseconds() } == true,
            )
        }
        val saved = result.getOrNull()
        if (saved == null) mutable.value = mutable.value.copy(editor = current.copy(saving = false, message = result.exceptionOrNull()?.message))
        else {
            val savedEditor = saved.editor()
            baseline = savedEditor
            mutable.value = mutable.value.copy(editor = savedEditor)
            load()
        }
    }

    private suspend fun revoke() {
        val editor = mutable.value.editor ?: return
        val saved = editor.saved ?: return
        if (editor.saving) return
        invalidate { it.copy(step = Step.Connection) }
        edit { it.copy(saving = true) }
        val result = withContext(defaultDispatcher) {
            settings.revoke(saved.id, saved.revision).fold(
                onSuccess = { settings.load(saved.id) },
                onFailure = { Result.failure(it) },
            )
        }
        mutable.value = mutable.value.copy(editor = result.getOrNull()?.editor()
            ?: editor.copy(saving = false, checking = false, verification = null, message = result.exceptionOrNull()?.message))
        if (editor.transport == McpConnectionSettings.Transport.Agent) refreshEngines()
        load()
    }

    private fun editAgent(transform: (McpWizardState.Agent) -> McpWizardState.Agent) {
        edit { editor ->
            if (editor.transport != McpConnectionSettings.Transport.Agent) editor
            else editor.copy(message = null, agent = transform(editor.agent).copy(approval = null))
        }
    }

    private fun updateVariable(index: Int, transform: (McpWizardState.Header) -> McpWizardState.Header) = editAgent { agent ->
        agent.copy(environment = agent.environment.mapIndexed { position, row -> if (position == index) transform(row) else row })
    }

    private suspend fun refreshEngines() {
        val engines = withContext(defaultDispatcher) { delegated.engines() }
        editAgent { it.copy(engines = engines) }
    }

    private suspend fun prepareAgent() {
        val editor = mutable.value.editor ?: return
        if (editor.transport != McpConnectionSettings.Transport.Agent || editor.saving) return
        val missing = buildList {
            if (editor.name.isBlank()) add("название")
            if (editor.agent.selectedEngines.isEmpty() && editor.saved == null) add("доверенные движки")
            if (editor.agent.prefix != McpDelegatedLaunchDetails.Prefix.Executable && editor.agent.target.isBlank()) {
                add("цель команды")
            }
            if (editor.agent.prefix == McpDelegatedLaunchDetails.Prefix.Executable && editor.agent.executable.isBlank()) {
                add("путь к исполняемому файлу")
            }
        }
        if (missing.isNotEmpty()) {
            edit { it.copy(message = "Заполните: ${missing.joinToString(", ")}") }
            return
        }
        if (editor.agent.manualPath && editor.agent.executable.isBlank()) {
            edit { it.copy(message = "Укажите абсолютный путь к программе") }
            return
        }
        edit { it.copy(saving = true, message = null) }
        val agent = editor.agent
        val environment = agent.environment.map { McpDelegatedLaunchDraft.Variable(it.name.trim(), it.value) }
        val details = McpDelegatedLaunchDetails(
            if (agent.manualPath || agent.prefix == McpDelegatedLaunchDetails.Prefix.Executable) agent.executable.trim() else "",
            agent.prefix, agent.target.trim(), agent.arguments.lines().filter(String::isNotEmpty),
            agent.selectedEngines, environment.map { it.name },
        )
        val result = withContext(defaultDispatcher) {
            delegated.prepare(McpDelegatedLaunchDraft(editor.id, editor.saved?.revision, editor.name, details, environment))
        }
        mutable.value = mutable.value.copy(
            editor = editor.copy(saving = false, message = result.exceptionOrNull()?.message, agent = agent.copy(approval = result.getOrNull())),
        )
    }

    private suspend fun approveAgent(approval: McpDelegatedLaunchApproval) {
        val editor = mutable.value.editor ?: return
        if (editor.saving || editor.agent.approval !== approval) return
        edit { it.copy(saving = true, message = null, agent = it.agent.copy(approval = null)) }
        val saved = withContext(defaultDispatcher) {
            delegated.enable(approval).fold(onSuccess = { settings.load(it) }, onFailure = { Result.failure(it) })
        }
        mutable.value = mutable.value.copy(
            editor = saved.getOrNull()?.editor() ?: editor.copy(
                saving = false, message = saved.exceptionOrNull()?.message, agent = editor.agent.copy(approval = null),
            ),
        )
        if (saved.isSuccess && saved.getOrNull() != null) baseline = mutable.value.editor
        refreshEngines()
        load()
    }

    private fun McpConnectionSettings.editor(): Editor = Editor(
        id = id, saved = this, name = name, endpoint = endpoint.orEmpty(), allowLocalAddresses = allowLocalAddresses,
        headers = headerNames.map { McpWizardState.Header(it, null) }, duration = duration, transport = transport,
        selectedProjects = projects.map { it.projectId }.toSet(), tools = projects.associate { it.projectId to it.permissions },
        agent = delegated?.let { details ->
            McpWizardState.Agent(
                selectedEngines = details.engineIds, prefix = details.prefix, executable = details.executable, target = details.target,
                manualPath = details.prefix != McpDelegatedLaunchDetails.Prefix.Executable && details.executable.isNotEmpty(),
                arguments = details.arguments.joinToString("\n"), environment = details.environmentNames.map { McpWizardState.Header(it, null) },
            )
        } ?: McpWizardState.Agent(),
    )
}
