package io.github.aequicor.heartbeat.uikitsandbox.registry

import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitParamValue
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitParamSpec
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitSection
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import java.nio.file.Files
import java.nio.file.Path

/**
 * Parses the machine-readable registry. The same file backs the catalog, the generated docs and the
 * `verifyUiKit` gate, so a fact cannot be edited in one place and silently diverge in another.
 */
object UiKitRegistryLoader {

    const val ClasspathResource: String = "uikit.yaml"

    fun loadFromClasspath(): UiKitRegistry {
        val text = UiKitRegistryLoader::class.java.getResourceAsStream("/$ClasspathResource")
            ?.bufferedReader(Charsets.UTF_8)
            ?.use { it.readText() }
            ?: throw UiKitRegistryException("Registry resource /$ClasspathResource is missing")
        return parse(text) { path ->
            UiKitRegistryLoader::class.java.getResourceAsStream("/$path")
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
        }
    }

    fun loadFromFile(registryFile: Path, snippetRoot: Path): UiKitRegistry {
        val text = Files.readString(registryFile)
        return parse(text) { path -> Files.readString(snippetRoot.resolve(path)) }
    }

    fun parse(text: String, snippetLoader: (String) -> String? = { null }): UiKitRegistry {
        val root = try {
            Yaml(SafeConstructor(LoaderOptions())).load<Any?>(text)
        } catch (error: Exception) {
            throw UiKitRegistryException("The registry is not valid YAML: ${error.message}")
        }
        val map = root as? Map<*, *>
            ?: throw UiKitRegistryException("The registry root must be a mapping")
        val version = map.int("version")
        val updatedAt = map.string("updated_at")
        val sectionSpecs = map.maps("sections").map { sectionMap ->
            val id = sectionMap.string("id")
            val section = UiKitSection.fromId(id)
                ?: throw UiKitRegistryException("Unknown section '$id' in the registry")
            UiKitSectionSpec(
                section = section,
                title = sectionMap.string("title"),
                description = sectionMap.string("description"),
            )
        }
        val entries = map.maps("entries").mapIndexed { index, entryMap ->
            parseEntry(entryMap, index, snippetLoader)
        }
        val duplicates = entries.groupingBy { it.id }.eachCount().filterValues { it > 1 }.keys
        if (duplicates.isNotEmpty()) {
            throw UiKitRegistryException("Duplicate entry ids: ${duplicates.joinToString()}")
        }
        return UiKitRegistry(
            version = version,
            updatedAt = updatedAt,
            sections = sectionSpecs,
            entries = entries,
        )
    }

    private fun parseEntry(
        map: Map<*, *>,
        index: Int,
        snippetLoader: (String) -> String?,
    ): UiKitEntry {
        val id = map.stringOrNull("id") ?: "entry#$index"
        fun field(name: String): String = try {
            map.string(name)
        } catch (error: UiKitRegistryException) {
            throw UiKitRegistryException("Entry '$id': ${error.message}")
        }
        fun <T> guarded(block: () -> T): T = try {
            block()
        } catch (error: UiKitRegistryException) {
            throw UiKitRegistryException("Entry '$id': ${error.message}")
        }

        val sectionId = field("section")
        val section = UiKitSection.fromId(sectionId)
            ?: throw UiKitRegistryException("Entry '$id': unknown section '$sectionId'")
        val statusId = field("status")
        val status = UiKitStatus.fromId(statusId)
            ?: throw UiKitRegistryException(
                "Entry '$id': unknown status '$statusId', expected ${UiKitStatus.ids.joinToString()}",
            )
        val sourceMap = map["source"] as? Map<*, *>
            ?: throw UiKitRegistryException("Entry '$id': source must be a mapping")
        val params = guarded {
            map.maps("initial_params").associate { paramMap ->
                val spec = parseParam(paramMap)
                spec.name to spec.value
            }
        }
        val examples = map.maps("examples").map { exampleMap ->
            val path = exampleMap.string("path")
            UiKitCodeExample(
                title = exampleMap.string("title"),
                path = path,
                code = snippetLoader(path)
                    ?: throw UiKitRegistryException("Entry '$id': snippet '$path' is missing"),
            )
        }
        return UiKitEntry(
            id = id,
            section = section,
            title = field("title"),
            summary = field("summary"),
            status = status,
            source = UiKitSource(
                name = sourceMap.string("name"),
                url = sourceMap.string("url"),
                license = sourceMap.string("license"),
                accessedAt = sourceMap.string("accessed_at"),
            ),
            categories = map.strings("categories"),
            tags = map.strings("tags"),
            files = map.strings("files"),
            tests = map.strings("tests"),
            states = map.strings("states"),
            defaultState = field("default_state"),
            initialParams = params,
            api = map.maps("api").map { UiKitApiItem(it.string("signature"), it.string("description")) },
            anatomy = map.strings("anatomy"),
            metrics = map.strings("metrics"),
            whenToUse = map.strings("when_to_use"),
            whenNotToUse = map.strings("when_not_to_use"),
            keyboard = map.strings("keyboard"),
            accessibility = map.strings("accessibility"),
            motion = map.strings("motion"),
            desktop = map.strings("desktop"),
            deviations = map.strings("deviations"),
            changelog = map.maps("changelog").map {
                UiKitChangelogEntry(it.string("date"), it.string("note"))
            },
            examples = examples,
            previewHeight = (map["preview_height"] as? Number)?.toInt() ?: DefaultPreviewHeight,
        )
    }

    private fun parseParam(map: Map<*, *>): UiKitParamSpec {
        val name = map.string("name")
        val type = map.string("type")
        val raw = map["value"] ?: throw UiKitRegistryException("Parameter '$name' has no value")
        val value = when (type) {
            "text" -> UiKitParamValue.Text(raw.toString())
            "number" -> UiKitParamValue.Number(
                (raw as? Number)?.toInt()
                    ?: throw UiKitRegistryException("Parameter '$name' must be a number"),
            )

            "toggle" -> UiKitParamValue.Toggle(
                raw as? Boolean
                    ?: throw UiKitRegistryException("Parameter '$name' must be a boolean"),
            )

            "choice" -> UiKitParamValue.Choice(raw.toString())
            else -> throw UiKitRegistryException(
                "Parameter '$name' has unknown type '$type', expected text, number, toggle or choice",
            )
        }
        return UiKitParamSpec(name, value)
    }

    private fun Map<*, *>.value(key: String): Any? = this[key]

    private fun Map<*, *>.stringOrNull(key: String): String? =
        when (val value = value(key)) {
            null -> null
            is String -> value
            is Number, is Boolean -> value.toString()
            else -> throw UiKitRegistryException("field '$key' must be a scalar")
        }

    private fun Map<*, *>.string(key: String): String =
        stringOrNull(key)?.takeIf { it.isNotBlank() }
            ?: throw UiKitRegistryException("field '$key' is required")

    private fun Map<*, *>.int(key: String): Int =
        (value(key) as? Number)?.toInt()
            ?: throw UiKitRegistryException("field '$key' must be a number")

    private fun Map<*, *>.strings(key: String): List<String> {
        val raw = value(key) ?: return emptyList()
        val list = raw as? List<*>
            ?: throw UiKitRegistryException("field '$key' must be a list")
        return list.map { it?.toString() ?: throw UiKitRegistryException("field '$key' has a null item") }
    }

    private fun Map<*, *>.maps(key: String): List<Map<*, *>> {
        val raw = value(key) ?: return emptyList()
        val list = raw as? List<*>
            ?: throw UiKitRegistryException("field '$key' must be a list")
        return list.map { item ->
            item as? Map<*, *>
                ?: throw UiKitRegistryException("field '$key' must contain mappings")
        }
    }

    private const val DefaultPreviewHeight = 360
}
