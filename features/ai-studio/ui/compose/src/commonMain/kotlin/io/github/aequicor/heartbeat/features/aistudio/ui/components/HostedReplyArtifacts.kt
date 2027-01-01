package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import ru.aequicor.uikit.chat.ChatFile

/** A linked HTML result is resolved by the Store, never by following a Markdown URL. */
internal fun Screen.Reply.hostedArtifacts(): List<ChatFile> {
    val previews = artifacts.filter { it.isHtml }.distinctBy { it.openId }
    return (listOfNotNull(result) + artifacts).distinctBy { it.id }
        .filter { it == result || !it.isHtml || it in previews }
        .map { file ->
            val inline = file in previews
            file.hostedFile().copy(
                ownerMessageId = id,
                displayInline = inline,
                htmlSourceUri = file.htmlSourceUri.takeIf { inline },
            )
        }
}
