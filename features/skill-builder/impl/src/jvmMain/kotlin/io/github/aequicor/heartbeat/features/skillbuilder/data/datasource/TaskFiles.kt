package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent.PromptFile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import java.net.URI
import java.nio.file.Path

/** Only user-supplied files from the task composer can accompany the worker's prompt. */
internal fun PromptMessage.taskFiles(
    input: Experiment,
    directory: String,
    embedded: Boolean,
): List<PromptFile> = taskAttachments.map { (id, name) ->
    val text = input.attachments.getValue(id)
    require(!containsSecrets(name) && !containsSecrets(text)) { "Во вложении обнаружены секретные данные." }
    val staged = files[id]
    when {
        staged != null -> PromptFile.ResourceLink(
            uri = Path.of(directory).resolve(staged).toUri().toASCIIString(),
            name = name,
            mimeType = "text/plain",
        )
        embedded -> PromptFile.Resource(
            uri = URI("attachment", null, "/$name", null).toASCIIString(),
            name = name,
            content = PromptFile.Resource.Content.Text(text),
            mimeType = "text/plain",
        )
        else -> PromptFile.Text("$name\n$text")
    }
}

internal fun PromptMessage.assessmentImages(supported: Boolean): List<PromptFile> =
    if (supported) frames.map { PromptFile.Image("image/png", it) } else listOf()
