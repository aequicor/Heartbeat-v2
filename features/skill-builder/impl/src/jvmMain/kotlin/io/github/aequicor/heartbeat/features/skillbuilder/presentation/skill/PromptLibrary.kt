package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStore
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private const val LibraryKey = "prompt_library"
private typealias StoredPrompts = Map<String, Map<String, String>>

/** A workspace preference shared by experiments. Only explicitly saved source templates enter this store. */
internal class PromptLibrary(
    private val preferences: PreferencesStore,
    private val ioDispatcher: CoroutineDispatcher,
) {

    private val writes = Mutex()

    suspend fun load(): Map<PromptStage, Map<String, String>> = withContext(ioDispatcher) {
        read().byStage()
    }

    suspend fun save(action: SkillAction.SavePromptTemplate): Map<PromptStage, Map<String, String>> =
        withContext(ioDispatcher) {
            require(action.stage != PromptStage.Execution) { "Промпт исполнителя задаётся в гипотезе." }
            val name = action.name.trim()
            check(name.isNotEmpty()) { "Укажите название шаблона." }
            writes.withLock {
                val previous = read()
                val key = action.stage.name
                val entries = previous[key].orEmpty() + (name to action.text)
                val updated = previous + (key to entries)
                runCatching { preferences.putString(LibraryKey, Json.encodeToString(updated)) }
                    .rethrowCancellation().getOrElse { fail("Не удалось сохранить шаблон.", it) }
                updated.byStage()
            }
        }

    private suspend fun read(): StoredPrompts = runCatching {
        Json.decodeFromString<StoredPrompts>(preferences.observeString(LibraryKey, "{}").first())
    }.rethrowCancellation().getOrElse { fail("Не удалось загрузить шаблоны.", it) }

    private fun StoredPrompts.byStage(): Map<PromptStage, Map<String, String>> =
        PromptStage.entries.filterNot { it == PromptStage.Execution || it == PromptStage.Refinement }
            .mapNotNull { stage -> this[stage.name]?.let { stage to it } }.toMap()

    private fun fail(message: String, cause: Throwable): Nothing {
        if (cause !is Exception) throw cause
        throw IllegalStateException(message, cause)
    }
}
