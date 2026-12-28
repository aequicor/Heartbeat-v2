package io.github.aequicor.heartbeat.features.skillbuilder.data.mapper

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.diffLines

private const val Start = "diff --git "
private const val NoNewline = "\\ No newline at end of file"
private val Hunk = Regex("""@@ -(\d+),(\d+) \+\d+,\d+ @@""")

/** Only accept the wizard's own patch format. Paths come exclusively from the validated changed-file list. */
internal fun ExecutionResult.Artifacts.toReplayFiles(before: Map<String, String?>): Map<String, String?> {
    check(!omittedFiles && !compactOmitted && before.keys == changedFiles.toSet()) {
        "Не все исходные файлы доступны для оценки."
    }
    if (changedFiles.isEmpty()) return mapOf()
    val patch = compactDiff ?: implementationDiff
    check(patch.startsWith(Start) && patch.endsWith('\n')) { "Отсутствуют сохранённые изменения." }
    val sections = patch.removePrefix(Start).dropLast(1).split("\n$Start")
    check(sections.size == changedFiles.size) { "Состав изменённых файлов не совпадает с сохранённым." }
    return changedFiles.zip(sections).associate { (name, section) ->
        val source = before.getValue(name)
        val lines = section.split('\n')
        val deletion = lines[1].startsWith("deleted file mode ")
        val executable = lines[1].endsWith(" 100755")
        val result = if (deletion) null else toPatchedText(source.orEmpty(), lines)
        check(toCompactPatch(name, source, result, executable) == "$Start$section\n") {
            "Изменения $name не совпадают с результатом исполнителя."
        }
        name to result
    }
}

private fun toPatchedText(source: String, lines: List<String>): String = buildString {
    val original = source.diffLines()
    var offset = 0
    var index = lines.indexOfFirst { it.startsWith("@@ ") }.takeIf { it >= 0 } ?: lines.size
    while (index < lines.size) {
        val header = checkNotNull(Hunk.matchEntire(lines[index++])) { "Неверный заголовок изменений." }
        val (start, count) = header.destructured
        val target = if (count == "0") start.toInt() else start.toInt() - 1
        check(target in offset..original.size) { "Изменился исходный файл." }
        while (offset < target) append(original[offset++])
        while (index < lines.size && !lines[index].startsWith("@@ ")) {
            val line = lines[index++]
            val kind = line.first()
            val last = lines.getOrNull(index) == NoNewline
            if (last) index++
            val value = line.drop(1) + if (last) "" else "\n"
            if (kind != '+') {
                check(original.getOrNull(offset++) == value) { "Исходный файл изменился после исполнения." }
            }
            if (kind != '-') append(value)
        }
    }
    while (offset < original.size) append(original[offset++])
}

/** In-place runs may leave the implementation installed. Recover preimages only from a full diff.
 * The caller verifies the entire original tree against the saved digest before opening the view.
 */
internal fun ExecutionResult.Artifacts.toOriginalFiles(): Map<String, String?> {
    if (changedFiles.isEmpty()) return configurationBefore
    val compact = checkNotNull(compactDiff) { "Нет полных исходных файлов для восстановления." }
    check(implementationDiff.endsWith('\n') && !omittedFiles && !compactOmitted) {
        "Нет полных исходных файлов для восстановления."
    }
    val sections = compact.removePrefix(Start).split("\n$Start")
    check(sections.size == changedFiles.size)
    val lines = implementationDiff.split('\n')
    var index = 0
    val originals = changedFiles.zip(sections).associate { (name, section) ->
        check(lines.getOrNull(index++) == "--- a/$name" && lines.getOrNull(index++) == "+++ b/$name") {
            "Состав исходных файлов изменился."
        }
        val first = index
        while (lines[index].startsWith('-') && !lines[index].startsWith("--- a/")) index++
        val original = lines.subList(first, index).joinToString("\n") { it.drop(1) }
        while (lines[index].startsWith('+')) index++
        name to original.takeUnless { section.substringAfter('\n').startsWith("new file mode ") }
    }
    return originals + configurationBefore
}
