package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.skillbuilder.api.SkillBuilderProjectCatalog
import io.github.aequicor.heartbeat.features.skillbuilder.api.SkillBuilderProjectCatalog.Outcome
import io.github.aequicor.heartbeat.features.skillbuilder.api.SkillBuilderProjectCatalog.Project
import io.github.aequicor.heartbeat.features.skillbuilder.db.SkillQueries
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

@ContributesBinding(AppScope::class)
public class SkillBuilderProjectCatalogImpl(
    private val connection: DatabaseConnection,
    @Named("io") private val ioDispatcher: CoroutineDispatcher,
) : SkillBuilderProjectCatalog {

    override suspend fun list(): Result<List<Project>> = access {
        catalogProjects().executeAsList().map {
            Project(it.id, it.name, checkNotNull(it.canonical_path), it.status == "ARCHIVED")
        }
    }

    override suspend fun directoryFor(id: String): Result<String> = access {
        val project = checkNotNull(catalogRecord(id).executeAsOneOrNull()) { "Проект недоступен." }
        val path = checkNotNull(project.canonical_path) { "Проект недоступен." }
        check(project.status == "ACTIVE" && canonical(path) == path) {
            "Папка проекта недоступна или изменилась. Откройте её заново."
        }
        path
    }

    override suspend fun open(directory: String, name: String?): Result<Outcome> = access {
        val path = canonical(directory) ?: return@access Outcome.InvalidDirectory
        val saved = catalogDirectory(path).executeAsOneOrNull()
        if (saved != null) {
            if (saved.status == "ARCHIVED") changeCatalogStatus("ACTIVE", saved.id)
            Outcome.Opened(saved.id)
        } else {
            val legacy = catalogPending(path, directory).executeAsList().firstOrNull {
                it.legacy_directory?.let(::canonical) == path
            }
            val preferred = name ?: legacy?.name ?: Path.of(path).fileName?.toString()
            register(path, preferred.orEmpty().trim(), legacy?.id)
        }
    }

    private fun SkillQueries.register(path: String, label: String, pending: String?): Outcome {
        val id = pending ?: Uuid.random().toString()
        val key = label.lowercase()
        return when {
            !validName(label) -> Outcome.InvalidName
            catalogName(key).executeAsOneOrNull() != null -> Outcome.NameConflict(label)
            else -> {
                if (pending == null) createCatalogProject(id, label, key, path)
                else reconnectProject(label, key, path, id)
                Outcome.Opened(id)
            }
        }
    }

    override suspend fun rename(id: String, name: String): Result<Unit> = access {
        val label = name.trim()
        check(validName(label)) { "Укажите другое название проекта." }
        check(catalogRecord(id).executeAsOneOrNull()?.status == "ACTIVE") { "Проект недоступен." }
        val key = label.lowercase()
        val other = catalogName(key).executeAsOneOrNull()
        check(other == null || other == id) { "Проект с таким названием уже существует." }
        renameCatalogProject(label, key, id)
    }

    override suspend fun archive(id: String): Result<Unit> = access {
        requireUnlocked(id)
        changeCatalogStatus("ARCHIVED", id)
    }

    override suspend fun restore(id: String): Result<Unit> = access {
        val path = checkNotNull(catalogRecord(id).executeAsOneOrNull()?.canonical_path) { "Проект недоступен." }
        check(canonical(path) == path) { "Папка недоступна или изменилась. Откройте её заново." }
        changeCatalogStatus("ACTIVE", id)
    }

    override suspend fun delete(id: String): Result<Unit> = access {
        requireUnlocked(id)
        deleteProjectExperiments(id)
        deleteCatalogProject(id)
    }

    private fun SkillQueries.requireUnlocked(id: String) {
        val path = checkNotNull(catalogRecord(id).executeAsOneOrNull()?.canonical_path) { "Проект недоступен." }
        check(!catalogGuarded(id, path).executeAsOne()) {
            "Сначала остановите исполнение и проверьте восстановление рабочей папки."
        }
    }

    private suspend fun <T> access(block: SkillQueries.() -> T): Result<T> = runCatching {
        withContext(ioDispatcher) {
            val queries = SkillQueries(connection.driver)
            queries.transactionWithResult { queries.block() }
        }
    }.rethrowCancellation()
}

private const val MaxProjectName = 120

private fun validName(name: String): Boolean {
    val reserved = name == "." || name == ".." || name.equals("Без папки", ignoreCase = true)
    return !reserved && name.length in 1..MaxProjectName && name.none { it.isISOControl() || it == '/' || it == '\\' }
}

private fun canonical(directory: String): String? = try {
    val path = Path.of(directory)
    if (path.isAbsolute && Files.isDirectory(path) && Files.isReadable(path)) path.toRealPath().toString() else null
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
} catch (_: java.nio.file.InvalidPathException) {
    null
}
