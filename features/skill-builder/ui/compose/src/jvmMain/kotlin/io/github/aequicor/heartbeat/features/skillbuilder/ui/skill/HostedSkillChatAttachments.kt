package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import ru.aequicor.uikit.chat.ChatFile

internal fun PromptAttachment.chatFile(): ChatFile = ChatFile(
    id = id, name = name, mime = mimeType ?: ChatFile.mediaType(name), size = sizeBytes,
    description = description.orEmpty(), originalUri = managedPath, deferred = deferred, canLink = true,
)

internal fun ChatFile.isManagedSkillFile(): Boolean = error == null && originalUri?.startsWith("skill-builder/") == true

internal fun ChatFile.promptAttachment(previous: PromptAttachment? = null): PromptAttachment = PromptAttachment(
    id = id, name = name,
    mimeType = if (previous != null && previous.name == name && previous.chatFile().mime == mime) {
        previous.mimeType
    } else mime,
    sizeBytes = size ?: bytes?.size?.toLong() ?: 0,
    managedPath = requireNotNull(originalUri), description = description.takeIf(String::isNotBlank),
    deferred = deferred,
)
