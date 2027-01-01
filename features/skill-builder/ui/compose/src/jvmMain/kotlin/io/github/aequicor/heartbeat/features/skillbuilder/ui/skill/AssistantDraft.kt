package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Assistant
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantChange

/** Unsent input survives closing the panel. A new proposal always starts a fresh review. */
internal class AssistantDraft {

    val references = SkillChatReferences()
    var text by mutableStateOf("")
    var files by mutableStateOf<List<PromptAttachment>>(listOf())
    private var restoredId: String? = null

    val hasContent: Boolean get() = text.isNotBlank() || files.isNotEmpty()

    fun restore(message: SkillState.AssistantMessage) {
        if (restoredId == message.id) return
        restoredId = message.id
        text = listOf(message.text, text).filter(String::isNotBlank).joinToString("\n")
        files = (message.files + files).distinctBy { it.id }
    }

    fun clear() {
        text = ""
        files = listOf()
    }

    class Review {

        var editing by mutableStateOf(false)
        var excluded by mutableStateOf<Set<String>>(setOf())
            private set
        var values by mutableStateOf<Map<String, String>>(mapOf())
            private set

        fun change(item: AssistantChange, text: String) {
            values = if (text == item.editor) values - item.id else values + (item.id to text)
        }

        fun include(id: String, included: Boolean) {
            excluded = if (included) excluded - id else excluded + id
        }

        fun action(id: String): Assistant.Edit = Assistant.Edit(id, values - excluded, excluded)

        fun clear() {
            editing = false
            excluded = setOf()
            values = mapOf()
        }
    }
}

internal val SkillState.assistantReady: Boolean
    get() = current != null && !assistant.running && !settingsOpen && !projectSettingsOpen && loadingProfiles.isEmpty()

internal val SkillState.assistantAvailable: Boolean
    get() = assistantReady && (seriesRunning || busy == null && !blocked)
