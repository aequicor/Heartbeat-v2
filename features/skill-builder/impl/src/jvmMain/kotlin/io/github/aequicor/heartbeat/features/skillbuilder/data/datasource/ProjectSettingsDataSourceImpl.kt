package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectSettingsDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotExclusion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotScope
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal class ProjectSettingsDataSourceImpl(
    private val ioDispatcher: CoroutineDispatcher,
) : ProjectSettingsDataSource {

    private val files = SettingsFiles()

    override suspend fun settings(root: String, repairPrivateIgnore: Boolean): ProjectSettings =
        withContext(ioDispatcher) { files.read(canonical(root), repairPrivateIgnore) }

    override suspend fun saveSettings(root: String, settings: ProjectSettings): Unit = withContext(ioDispatcher) {
        files.write(canonical(root), settings)
    }

    override suspend fun validateExclusions(root: String, paths: Collection<String>): List<String> =
        withContext(ioDispatcher) {
            val directory = canonical(root)
            paths.mapNotNull { files.candidatePath(directory, it) }.distinct().sorted()
        }

    override suspend fun extendExclusions(
        root: String,
        paths: Collection<String>,
        scope: SnapshotScope,
    ): ProjectSettings = withContext(ioDispatcher) {
        val directory = canonical(root)
        val before = files.read(directory)
        val existing = before.exclusions.mapTo(mutableSetOf()) { it.path }
        val additions = paths.mapNotNull { files.candidatePath(directory, it) }
            .filterNot { path ->
                existing.any { old -> path == old || path.startsWith("$old/") || old.startsWith("$path/") }
            }
            .distinct()
            .sorted()
            .map { SnapshotExclusion(it, scope) }
        if (additions.isEmpty()) return@withContext before
        val merged = ProjectSettings(
            (before.exclusions + additions).distinctBy { it.path }.sortedBy { it.path },
        )
        check(merged.exclusions.size <= SnapshotExclusionLimit) { "Слишком много исключений снимка." }
        files.write(directory, merged)
        val saved = files.read(directory)
        check(saved == merged) { "Не удалось проверить сохранённый конфиг исключений." }
        saved
    }

    private fun canonical(root: String): Path {
        val directory = Path.of(root).toRealPath()
        check(Files.isDirectory(directory, NOFOLLOW_LINKS)) { "Папка проекта недоступна." }
        return directory
    }

    private inner class SettingsFiles {

        private val json = Json {
            prettyPrint = true
            prettyPrintIndent = "  "
        }

        fun read(root: Path, repairPrivateIgnore: Boolean = true): ProjectSettings {
            val values = linkedMapOf<String, SnapshotScope>()
            fun merge(paths: List<String>, scope: SnapshotScope) {
                paths.forEach { path ->
                    if (values[path] != SnapshotScope.Private) values[path] = scope
                }
            }
            // The old single-file format is treated as local: its entries may contain private paths.
            merge(readFile(root.resolve(SettingsDirectory).resolve(SettingsFile)), SnapshotScope.Private)
            merge(
                readFile(root.resolve(SettingsDirectory).resolve(PublicSettingsDirectory).resolve(SettingsFile)),
                SnapshotScope.Public,
            )
            val privateDirectory = root.resolve(SettingsDirectory).resolve(PrivateSettingsDirectory)
            val privateFile = privateDirectory.resolve(SettingsFile)
            if (repairPrivateIgnore && Files.exists(privateFile, NOFOLLOW_LINKS)) writePrivateIgnore(privateDirectory)
            merge(readFile(privateFile), SnapshotScope.Private)
            return ProjectSettings(
                values.map { (path, scope) -> SnapshotExclusion(path, scope) }.sortedBy { it.path },
            )
        }

        fun write(root: Path, settings: ProjectSettings) {
            val resolved = linkedMapOf<String, SnapshotScope>()
            settings.exclusions.forEach { exclusion ->
                val path = relativePath(exclusion.path)
                val scope = if (resolved[path] == SnapshotScope.Private) SnapshotScope.Private else exclusion.scope
                resolved[path] = scope
            }
            val public = resolved.filterValues { it == SnapshotScope.Public }.keys.sorted()
            val private = resolved.filterValues { it == SnapshotScope.Private }.keys.sorted()
            val publicDirectory = settingsDirectory(root, PublicSettingsDirectory, private = false)
            val privateDirectory = settingsDirectory(root, PrivateSettingsDirectory, private = true)
            writePrivateIgnore(privateDirectory)
            writeFile(publicDirectory.resolve(SettingsFile), public, private = false)
            writeFile(privateDirectory.resolve(SettingsFile), private, private = true)
            Files.deleteIfExists(root.resolve(SettingsDirectory).resolve(SettingsFile))
        }

        private fun readFile(file: Path): List<String> {
            if (Files.notExists(file, NOFOLLOW_LINKS)) return listOf()
            check(Files.isRegularFile(file, NOFOLLOW_LINKS) && !Files.isSymbolicLink(file)) {
                "Настройки мастера должны быть обычным файлом."
            }
            check(Files.size(file) <= SettingsContentLimit) { "Настройки мастера слишком большие." }
            val content = Files.readAllBytes(file).toString(Charsets.UTF_8).removePrefix("\uFEFF")
            val settings = try {
                json.decodeFromString<ProjectSettingsDto>(content)
            } catch (cause: SerializationException) {
                throw IllegalStateException("Не удалось прочитать настройки мастера: ${file.fileName}.", cause)
            }
            check(settings.snapshotExcludes.size <= SnapshotExclusionLimit) {
                "Слишком много исключений снимка в настройках мастера."
            }
            return settings.snapshotExcludes.map(::relativePath)
        }

        private fun writeFile(file: Path, paths: List<String>, private: Boolean) {
            if (paths.isEmpty()) {
                Files.deleteIfExists(file)
                return
            }
            val staging = Files.createTempFile(file.parent, ".heartbeat-settings-", ".tmp")
            try {
                protect(staging, private)
                Files.write(staging, (json.encodeToString(ProjectSettingsDto(paths)) + "\n").toByteArray())
                Files.move(staging, file, ATOMIC_MOVE, REPLACE_EXISTING)
                protect(file, private)
            } finally {
                Files.deleteIfExists(staging)
            }
        }

        private fun protect(file: Path, private: Boolean) {
            if (Files.getFileStore(file).supportsFileAttributeView("posix")) {
                Files.setPosixFilePermissions(
                    file,
                    PosixFilePermissions.fromString(if (private) "rw-------" else "rw-r--r--"),
                )
            }
        }

        private fun settingsDirectory(root: Path, name: String, private: Boolean): Path {
            val base = root.resolve(SettingsDirectory)
            val directory = base.resolve(name)
            for (path in listOf(base, directory)) {
                if (Files.exists(path, NOFOLLOW_LINKS)) {
                    check(Files.isDirectory(path, NOFOLLOW_LINKS) && !Files.isSymbolicLink(path)) {
                        "Настройки мастера должны находиться в каталоге."
                    }
                } else {
                    Files.createDirectory(path)
                    if (private && path == directory &&
                        Files.getFileStore(path).supportsFileAttributeView("posix")) {
                        Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"))
                    }
                }
            }
            return directory
        }

        private fun writePrivateIgnore(directory: Path) {
            if (Files.notExists(directory, NOFOLLOW_LINKS)) return
            check(Files.isDirectory(directory, NOFOLLOW_LINKS) && !Files.isSymbolicLink(directory)) {
                "Каталог локальных настроек должен быть обычным каталогом."
            }
            val ignore = directory.resolve(PrivateIgnoreFile)
            check(Files.notExists(ignore, NOFOLLOW_LINKS) ||
                Files.isRegularFile(ignore, NOFOLLOW_LINKS) && !Files.isSymbolicLink(ignore)) {
                "Файл .gitignore локальных настроек должен быть обычным файлом."
            }
            if (Files.notExists(ignore, NOFOLLOW_LINKS)) {
                Files.write(ignore, PrivateIgnoreContent.toByteArray())
                return
            }
            val rules = if (Files.size(ignore) <= SettingsContentLimit) {
                Files.readAllBytes(ignore).toString(Charsets.UTF_8).lineSequence()
                    .map(String::trim).filter(String::isNotEmpty).toList()
            } else {
                listOf()
            }
            if (rules != PrivateIgnoreRules) {
                Files.write(ignore, PrivateIgnoreContent.toByteArray())
            }
        }

        private fun relativePath(raw: String): String {
            val value = raw.trim().trimEnd('/')
            check(value.isNotEmpty() && value.none(Char::isISOControl)) {
                "Некорректный путь в исключениях снимка: $raw"
            }
            val path = try {
                Path.of(value)
            } catch (cause: InvalidPathException) {
                throw IllegalStateException("Некорректный путь в исключениях снимка: $raw", cause)
            }
            check(path.root == null && path.normalize() == path && path.none { it.toString() == ".." }) {
                "Некорректный путь в исключениях снимка: $raw"
            }
            val portable = path.joinToString("/") { it.toString() }
            check(portable != "AGENTS.md" && portable != "skills" && !portable.startsWith("skills/")) {
                "Нельзя исключить AGENTS.md или skills из снимка мастера."
            }
            check(portable != ".heartbeat" && !portable.startsWith(".heartbeat/")) {
                "Нельзя исключить служебную папку .heartbeat из снимка мастера."
            }
            return portable
        }

        fun candidatePath(root: Path, raw: String): String? {
            val portable = runCatching { relativePath(raw) }.getOrNull() ?: return null
            var path = root
            val linked = Path.of(portable).any { part ->
                path = path.resolve(part)
                Files.isSymbolicLink(path)
            }
            return portable.takeIf {
                !linked && (Files.isDirectory(path, NOFOLLOW_LINKS) || Files.isRegularFile(path, NOFOLLOW_LINKS))
            }
        }
    }
}

@Serializable
private data class ProjectSettingsDto(
    val snapshotExcludes: List<String> = listOf(),
)

private const val SettingsDirectory = ".heartbeat"
private const val SettingsFile = "skill-builder.json"
private const val PublicSettingsDirectory = "pub"
private const val PrivateSettingsDirectory = "private"
private const val PrivateIgnoreFile = ".gitignore"
private const val PrivateIgnoreContent = "*\n!.gitignore\n"
private val PrivateIgnoreRules = listOf("*", "!.gitignore")
private const val SettingsContentLimit = 65_536
private const val SnapshotExclusionLimit = 128
