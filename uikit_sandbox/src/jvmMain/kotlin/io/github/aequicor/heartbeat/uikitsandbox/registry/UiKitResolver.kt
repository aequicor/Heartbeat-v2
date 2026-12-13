package io.github.aequicor.heartbeat.uikitsandbox.registry

import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitLaunch
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitParamValue
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitSection

/** Result of resolving a typed launch against the registry. */
sealed interface UiKitResolution {

    data class Found(
        val entry: UiKitEntry,
        val state: String,
        val params: Map<String, UiKitParamValue>,
    ) : UiKitResolution

    data class UnknownId(
        val section: UiKitSection,
        val id: String,
        val suggestions: List<UiKitEntry>,
    ) : UiKitResolution

    data class UnknownState(
        val entry: UiKitEntry,
        val state: String,
        val known: List<String>,
    ) : UiKitResolution
}

/**
 * Resolves an id and a state. An unknown value is a first-class result with suggestions; the
 * catalog renders an explicit error screen and never substitutes the first entry.
 */
object UiKitResolver {

    fun resolve(launch: UiKitLaunch, registry: UiKitRegistry): UiKitResolution {
        val entry = registry.entry(launch.id)
        if (entry == null || entry.section != launch.section) {
            return UiKitResolution.UnknownId(
                section = launch.section,
                id = launch.id,
                suggestions = suggest(registry, launch.section, launch.id),
            )
        }
        if (launch.state !in entry.states) {
            return UiKitResolution.UnknownState(
                entry = entry,
                state = launch.state,
                known = entry.states,
            )
        }
        return UiKitResolution.Found(
            entry = entry,
            state = launch.state,
            params = entry.initialParams + launch.params,
        )
    }

    /** Nearest ids of the section, so the error screen can offer a route instead of a dead end. */
    fun suggest(registry: UiKitRegistry, section: UiKitSection, id: String, limit: Int = 3): List<UiKitEntry> =
        registry.entriesIn(section)
            .sortedBy { distance(it.id, id) }
            .take(limit)

    private fun distance(first: String, second: String): Int {
        if (first == second) return 0
        val previous = IntArray(second.length + 1) { it }
        val current = IntArray(second.length + 1)
        for (i in 1..first.length) {
            current[0] = i
            for (j in 1..second.length) {
                val substitution = previous[j - 1] + if (first[i - 1] == second[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, substitution)
            }
            previous.indices.forEach { previous[it] = current[it] }
        }
        return previous[second.length]
    }
}
