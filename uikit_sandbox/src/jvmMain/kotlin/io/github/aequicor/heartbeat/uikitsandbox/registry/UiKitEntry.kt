package io.github.aequicor.heartbeat.uikitsandbox.registry

import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitParamValue
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitSection

/**
 * Status of an element relative to its source. `reference` means the source is documented but the
 * behaviour is not implemented here; `ported` means the specification and behaviour were transferred;
 * `adapted` means the source was changed for Aurora; `native` means Aurora owns the design.
 */
enum class UiKitStatus(
    val id: String,
    val label: String,
) {
    Reference("reference", "Reference"),
    Ported("ported", "Ported"),
    Adapted("adapted", "Adapted"),
    Native("native", "Native"),
    ;

    companion object {
        fun fromId(raw: String): UiKitStatus? = entries.firstOrNull { it.id == raw }
        val ids: List<String> = entries.map { it.id }
    }
}

/** Source of an element: name, canonical URL, licence and the access date. */
data class UiKitSource(
    val name: String,
    val url: String,
    val license: String,
    val accessedAt: String,
)

/** One row of the API table of a docs page. */
data class UiKitApiItem(
    val signature: String,
    val description: String,
)

/** Copyable code example. [path] is relative to the `snippets` resource root. */
data class UiKitCodeExample(
    val title: String,
    val path: String,
    val code: String,
)

data class UiKitChangelogEntry(
    val date: String,
    val note: String,
)

data class UiKitCategoryCount(
    val name: String,
    val count: Int,
)

/**
 * One element of the kit. Every docs fact comes from this record; the manual prose is stored in the
 * same record so the catalog and the generated Markdown cannot disagree.
 */
data class UiKitEntry(
    val id: String,
    val section: UiKitSection,
    val title: String,
    val summary: String,
    val status: UiKitStatus,
    val source: UiKitSource,
    val categories: List<String>,
    val tags: List<String>,
    val files: List<String>,
    val tests: List<String>,
    val states: List<String>,
    val defaultState: String,
    val initialParams: Map<String, UiKitParamValue>,
    val api: List<UiKitApiItem>,
    val anatomy: List<String>,
    val metrics: List<String>,
    val whenToUse: List<String>,
    val whenNotToUse: List<String>,
    val keyboard: List<String>,
    val accessibility: List<String>,
    val motion: List<String>,
    val desktop: List<String>,
    val deviations: List<String>,
    val changelog: List<UiKitChangelogEntry>,
    val examples: List<UiKitCodeExample>,
    val previewHeight: Int,
) {
    val route: String
        get() = "${section.id}/$id"
}

/** Section metadata declared by the registry and cross-checked against [UiKitSection]. */
data class UiKitSectionSpec(
    val section: UiKitSection,
    val title: String,
    val description: String,
)

/** The whole catalog. Entry order is the registry order, which is the review order. */
data class UiKitRegistry(
    val version: Int,
    val updatedAt: String,
    val sections: List<UiKitSectionSpec>,
    val entries: List<UiKitEntry>,
) {
    val total: Int
        get() = entries.size

    fun entry(id: String): UiKitEntry? = entries.firstOrNull { it.id == id }

    fun entriesIn(section: UiKitSection): List<UiKitEntry> = entries.filter { it.section == section }

    fun count(section: UiKitSection): Int = entries.count { it.section == section }

    fun categoriesIn(section: UiKitSection): List<UiKitCategoryCount> =
        entriesIn(section)
            .flatMap { it.categories }
            .groupingBy { it }
            .eachCount()
            .map { (name, count) -> UiKitCategoryCount(name, count) }
            .sortedBy { it.name }
}

class UiKitRegistryException(message: String) : IllegalArgumentException(message)
