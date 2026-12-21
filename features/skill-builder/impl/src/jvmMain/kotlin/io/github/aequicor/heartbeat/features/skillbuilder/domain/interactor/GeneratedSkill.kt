package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.error.YAMLException

private const val MaxSkillName = 64
private const val MaxSkillDescription = 1024
private val SkillName = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
private val SkillFields = setOf("name", "description", "license", "allowed-tools", "metadata")
private val UnfinishedInstruction = Regex("""[ ]{0,3}\[TODO:.*\][ \t]*""")

/** Follow skill-creator's quick_validate.py and require a nonempty body and a matching directory name. */
internal fun validateGeneratedSkill(path: String, content: String) {
    val lines = content.lines()
    val end = lines.indices.firstOrNull { it > 0 && lines[it].trimEnd() == "---" }
    require(lines.first() == "---" && end != null) { "В $path нужен YAML-заголовок между строками ---." }
    val fields = parseSkillHeader(path, lines.subList(1, end).joinToString("\n"))
    val name = path.substringBeforeLast('/').substringAfterLast('/')
    require(name.length <= MaxSkillName && SkillName.matches(name) && fields["name"] == name) {
        "В $path поле name должно совпадать с именем каталога из строчных латинских букв, цифр и одиночных дефисов."
    }
    val description = (fields["description"] as? String)?.trim()
    require(!description.isNullOrEmpty() && description.codePointCount(0, description.length) <= MaxSkillDescription &&
        '<' !in description && '>' !in description && !description.startsWith("[TODO:")
    ) {
        "В $path укажите текст description до $MaxSkillDescription символов без угловых скобок и заглушек."
    }
    checkSkillBody(path, lines.subList(end + 1, lines.size))
}

private fun parseSkillHeader(path: String, header: String): Map<*, *> {
    val options = LoaderOptions().apply {
        isAllowDuplicateKeys = false
        isWrappedToRootException = true
    }
    val fields = try {
        Yaml(SafeConstructor(options)).load<Any?>(header)
    } catch (_: YAMLException) {
        // Parser exceptions can contain excerpts of the submitted document.
        throw IllegalArgumentException("Проверьте синтаксис YAML и повторяющиеся поля в $path.")
    }
    require(fields is Map<*, *> && fields.keys.all { it is String && it in SkillFields }) {
        "В YAML-заголовке $path допустимы только поля ${SkillFields.joinToString()}."
    }
    return fields
}

private fun checkSkillBody(path: String, body: List<String>) {
    require(body.any(String::isNotBlank)) { "В $path после YAML-заголовка нужна инструкция." }
    require(body.asSequence().outsideCodeFences().none(UnfinishedInstruction::matches)) {
        "Замените заглушку [TODO: ...] в $path инструкцией."
    }
}
