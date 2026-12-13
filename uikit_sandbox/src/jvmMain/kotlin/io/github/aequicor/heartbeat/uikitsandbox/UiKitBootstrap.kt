package io.github.aequicor.heartbeat.uikitsandbox

import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitEffectiveLaunch
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitInitial
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitLaunch
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitLaunchResolver
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitLaunchResult
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitParamValue
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitEntry
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistry
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistryException
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistryLoader
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitResolution
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitResolver

/** Everything the catalog needs to show a route, or an explicit reason why it cannot. */
sealed interface UiKitBootstrap {

    data class Ready(
        val registry: UiKitRegistry,
        val effective: UiKitEffectiveLaunch,
        val entry: UiKitEntry,
        val state: String,
        val params: Map<String, UiKitParamValue>,
    ) : UiKitBootstrap

    data class Failed(
        val title: String,
        val detail: String,
        val hint: String,
        val alternatives: List<String> = emptyList(),
        val registry: UiKitRegistry? = null,
        val effective: UiKitEffectiveLaunch? = null,
    ) : UiKitBootstrap
}

/**
 * Loads the registry and resolves the typed launch. The override is applied before the route is
 * resolved; an unknown id, state or override value produces [UiKitBootstrap.Failed] and never a
 * silent fallback.
 */
object UiKitBootstrapLoader {

    fun load(
        initial: UiKitLaunch = UiKitInitial.launch,
        registryProvider: () -> UiKitRegistry = { UiKitRegistryLoader.loadFromClasspath() },
        environment: Map<String, String> = System.getenv(),
        properties: Map<String, String> = systemProperties(),
    ): UiKitBootstrap {
        val registry = try {
            registryProvider()
        } catch (error: UiKitRegistryException) {
            return UiKitBootstrap.Failed(
                title = "Реестр кита не загрузился",
                detail = error.message.orEmpty(),
                hint = "Проверьте uikit_sandbox/registry/uikit.yaml и перезапустите :uikit_sandbox:runUiKitSandbox.",
            )
        }
        val launchResult = UiKitLaunchResolver.resolve(
            base = initial,
            environment = environment,
            properties = properties,
        )
        val effective = when (launchResult) {
            is UiKitLaunchResult.Resolved -> launchResult.effective
            is UiKitLaunchResult.Invalid -> {
                return UiKitBootstrap.Failed(
                    title = "Некорректный override маршрута",
                    detail = "Поле '${launchResult.field}' = '${launchResult.raw}': ${launchResult.hint}",
                    hint = "Исправьте -Phb.uikit.${launchResult.field} или HB_UIKIT_${launchResult.field.uppercase()}. " +
                        "Код в UiKitInitial.kt остаётся главным способом задать маршрут.",
                    alternatives = listOf(
                        "section: " + io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitSection.ids.joinToString(),
                        "state: " + registry.entriesIn(initial.section).flatMap { it.states }.distinct().joinToString(),
                    ),
                    registry = registry,
                    effective = launchResult.fallback,
                )
            }
        }
        val launch = effective.launch
        return when (val resolution = UiKitResolver.resolve(launch, registry)) {
            is UiKitResolution.Found -> UiKitBootstrap.Ready(
                registry = registry,
                effective = effective,
                entry = resolution.entry,
                state = resolution.state,
                params = resolution.params,
            )

            is UiKitResolution.UnknownId -> UiKitBootstrap.Failed(
                title = "Элемент '${launch.id}' не найден",
                detail = "В разделе ${launch.section.title} нет элемента с id '${launch.id}'.",
                hint = "Откройте один из ближайших маршрутов или исправьте id в UiKitInitial.launch " +
                    "(и при необходимости -Phb.uikit.id).",
                alternatives = resolution.suggestions.map { "${it.section.id}/${it.id} — ${it.title}" },
                registry = registry,
                effective = effective,
            )

            is UiKitResolution.UnknownState -> UiKitBootstrap.Failed(
                title = "Состояние '${launch.state}' не найдено",
                detail = "У элемента ${resolution.entry.route} нет состояния '${launch.state}'.",
                hint = "Доступные состояния: ${resolution.known.joinToString()}. " +
                    "Задайте state в UiKitInitial.launch или через -Phb.uikit.state.",
                alternatives = resolution.known.map { "${resolution.entry.route}@$it" },
                registry = registry,
                effective = effective,
            )
        }
    }

    private fun systemProperties(): Map<String, String> =
        System.getProperties().entries.associate { (key, value) -> key.toString() to value.toString() }
}
