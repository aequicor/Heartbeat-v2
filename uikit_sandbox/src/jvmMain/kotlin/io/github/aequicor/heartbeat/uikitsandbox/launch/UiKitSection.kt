package io.github.aequicor.heartbeat.uikitsandbox.launch

/**
 * The five top-level areas of the catalog. The shape is a closed enum on purpose: a route is
 * typed, icons can never be listed as components and illustrations can never be listed as
 * resources.
 */
enum class UiKitSection(
    val id: String,
    val title: String,
    val description: String,
) {
    Components(
        id = "components",
        title = "Components",
        description = "Компоненты и паттерны: действия, поля, оверлеи и поверхности агентской студии.",
    ),
    Rows(
        id = "rows",
        title = "Rows",
        description = "Строки списков, настроек, дерева и таблиц: выбор, вложенность и плотность.",
    ),
    Icons(
        id = "icons",
        title = "Icons",
        description = "Семантические глифы кита и их связь с ассетами Tabler/Lucide.",
    ),
    Illustrations(
        id = "illustrations",
        title = "Illustrations",
        description = "Векторные иллюстрации пустых и переходных состояний.",
    ),
    Resources(
        id = "resources",
        title = "Resources",
        description = "Шрифты, логотипы, изображения и строковые ресурсы с лицензиями.",
    ),
    ;

    /** Directory of the generated docs pages for this section. */
    val docsDirectory: String
        get() = id

    companion object {
        fun fromId(raw: String): UiKitSection? = entries.firstOrNull { it.id == raw }

        val ids: List<String> = entries.map { it.id }
    }
}
