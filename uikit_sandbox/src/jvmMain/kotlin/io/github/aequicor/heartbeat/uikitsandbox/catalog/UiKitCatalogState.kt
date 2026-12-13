package io.github.aequicor.heartbeat.uikitsandbox.catalog

import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitLaunch
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitSection
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitCategoryCount
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitEntry
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistry

/** Local navigation state of the catalog; the launch route is copied into it once at start. */
data class UiKitCatalogState(
    val section: UiKitSection,
    val query: String = "",
    val category: String? = null,
    val selectedId: String? = null,
    val previewState: String? = null,
)

/** Reason of an empty list; the empty state names the next useful action. */
enum class UiKitEmptyReason {
    EmptySection,
    NoSearchResults,
    NoCategoryResults,
}

data class UiKitCatalogView(
    val section: UiKitSection,
    val entries: List<UiKitEntry>,
    val totalInSection: Int,
    val categories: List<UiKitCategoryCount>,
    val selected: UiKitEntry?,
    val previewState: String?,
    val emptyReason: UiKitEmptyReason?,
) {
    val resultCount: Int
        get() = entries.size

    val counter: String
        get() = "$resultCount из $totalInSection"
}

/**
 * Pure catalog filter: the UI renders this view, and the tests check search, categories, counters
 * and the empty reasons without a Compose scene.
 */
object UiKitCatalog {

    fun initial(launch: UiKitLaunch, registry: UiKitRegistry): UiKitCatalogState {
        val entry = registry.entry(launch.id)
        return UiKitCatalogState(
            section = launch.section,
            selectedId = entry?.id ?: registry.entriesIn(launch.section).firstOrNull()?.id,
            previewState = launch.state,
        )
    }

    fun view(registry: UiKitRegistry, state: UiKitCatalogState): UiKitCatalogView {
        val inSection = registry.entriesIn(state.section)
        val categories = registry.categoriesIn(state.section)
        val filtered = inSection.filter { entry ->
            matchesQuery(entry, state.query) &&
                (state.category == null || state.category in entry.categories)
        }
        val selected = filtered.firstOrNull { it.id == state.selectedId } ?: filtered.firstOrNull()
        val previewState = selected?.let { entry ->
            state.previewState?.takeIf { it in entry.states } ?: entry.defaultState
        }
        val emptyReason = when {
            filtered.isNotEmpty() -> null
            inSection.isEmpty() -> UiKitEmptyReason.EmptySection
            state.query.isNotBlank() -> UiKitEmptyReason.NoSearchResults
            else -> UiKitEmptyReason.NoCategoryResults
        }
        return UiKitCatalogView(
            section = state.section,
            entries = filtered,
            totalInSection = inSection.size,
            categories = categories,
            selected = selected,
            previewState = previewState,
            emptyReason = emptyReason,
        )
    }

    fun selectSection(
        state: UiKitCatalogState,
        registry: UiKitRegistry,
        section: UiKitSection,
    ): UiKitCatalogState {
        if (section == state.section) return state
        val entries = registry.entriesIn(section)
        return state.copy(
            section = section,
            query = "",
            category = null,
            selectedId = entries.firstOrNull()?.id,
            previewState = entries.firstOrNull()?.defaultState,
        )
    }

    fun selectEntry(state: UiKitCatalogState, entry: UiKitEntry): UiKitCatalogState =
        state.copy(
            section = entry.section,
            selectedId = entry.id,
            previewState = entry.defaultState,
        )

    fun setPreviewState(state: UiKitCatalogState, entry: UiKitEntry, value: String): UiKitCatalogState =
        if (value in entry.states) {
            state.copy(previewState = value)
        } else {
            state
        }

    fun matchesQuery(entry: UiKitEntry, query: String): Boolean {
        val needle = query.trim()
        if (needle.isEmpty()) return true
        return listOf(
            entry.id,
            entry.title,
            entry.summary,
            entry.section.title,
            entry.tags.joinToString(" "),
            entry.categories.joinToString(" "),
        ).any { it.contains(needle, ignoreCase = true) }
    }
}
