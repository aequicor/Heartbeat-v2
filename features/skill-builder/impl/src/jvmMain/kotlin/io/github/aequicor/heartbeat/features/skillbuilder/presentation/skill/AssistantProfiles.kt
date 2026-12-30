package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardReply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.isPrivateOption
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.page
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.withExecution
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Choices
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Discovery uses a preview session. It never applies a profile or sends a task to the selected model. */
internal class AssistantProfiles(
    private val client: AgentDataSource,
    private val workspace: WorkspaceDataSource,
    private val project: suspend (Experiment) -> String,
) {

    suspend fun read(input: Experiment, request: WizardReply): String = try {
        val target = requireNotNull(request.target)
        val role = target.substringBefore('@').removePrefix("models:")
        val stage = requireNotNull(Stage.entries.singleOrNull { it.name.lowercase() == role })
        val engine = request.catalogEngine ?: stage.profile(input).engine
        require(engine in client.engines)
        val profile = EngineProfile(engine = engine, model = request.catalogModel.orEmpty())
        val choices = preview(input, stage, profile)
        buildJsonObject {
            put("role", role)
            put("engine", engine)
            put("model", choices.profile.model)
            put("modes", Json.encodeToJsonElement(choices.modes))
            put("efforts", Json.encodeToJsonElement(choices.efforts))
            putJsonObject("options") {
                for (option in choices.options.filterNot { isPrivateOption(it.id) }) {
                    putJsonObject(option.id) {
                        put("name", option.name)
                        put("current", choices.profile.options[option.id])
                        put("toggle", option.toggle)
                        put("choices", Json.encodeToJsonElement(option.choices))
                    }
                }
            }
            put("models", Json.encodeToJsonElement(choices.models.mapValues { choices.modelLabel(it.key) }))
        }.page(target.substringBefore('@'), target.substringAfter('@', "0"))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: IllegalStateException) {
        "Cannot preview this profile. Read the engine catalog without a model or ask the user."
    } catch (_: IllegalArgumentException) {
        "Invalid role, engine or model. Use an available id."
    }

    suspend fun validate(base: Experiment, draft: Experiment) {
        for (stage in Stage.entries) {
            val profile = stage.profile(draft)
            if (profile == stage.profile(base)) continue
            require(profile.engine in client.engines) { "${stage.label} · движок недоступен." }
            require(!profile.requiresGuard || draft.project != ":unbound:" || stage == Stage.Assistant) {
                "${stage.label} · для изменения файлов выберите папку проекта."
            }
            val choices = preview(draft, stage, profile)
            require(profile.mode.isNotBlank() || !choices.profile.requiresGuard || stage.profile(base).requiresGuard) {
                "${stage.label} · явно выберите режим доступа для нового профиля."
            }
            require(choices.isReady && choices.matches(profile)) {
                "${stage.label} · модель, усилие, режим или параметры недоступны. Обновите предложение."
            }
        }
    }

    private suspend fun preview(input: Experiment, stage: Stage, profile: EngineProfile): Choices {
        val bound = input.project != ":unbound:"
        val root = if (bound) project(input) else null
        suspend fun discover(path: String): Choices {
            val settings = client.discover(input.withExecution(profile), path)
            return if (stage == Stage.Assistant) settings.assistantChoices(profile)
            else settings.choices(profile, bound)
        }
        return when {
            stage == Stage.Assistant -> workspace.dialog(root, ::discover)
            root != null -> discover(root)
            else -> workspace.isolated(null, copyProject = false, action = ::discover)
        }
    }
}

private fun Choices.matches(requested: EngineProfile): Boolean {
    fun available(id: String, current: String, choices: Map<String, String>) =
        id.isBlank() || id == current && (choices.isEmpty() || id in choices)

    val modelMatches = available(requested.model, profile.model, models) &&
        available(requested.effort, profile.effort, efforts)
    val accessMatches = available(requested.mode, profile.mode, modes) && validSubagentEffort
    return modelMatches && accessMatches && requested.options.all { (id, value) ->
        val option = options.singleOrNull { it.id == id }
        option != null && profile.options[id] == value &&
            (option.choices.isEmpty() || value in option.choices)
    }
}
