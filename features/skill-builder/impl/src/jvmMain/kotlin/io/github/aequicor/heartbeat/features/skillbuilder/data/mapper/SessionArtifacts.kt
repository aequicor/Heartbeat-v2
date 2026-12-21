package io.github.aequicor.heartbeat.features.skillbuilder.data.mapper

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import java.util.Base64

private const val MaxIllustrations = 6
private const val MaxEncodedFrame = 4 * 1024 * 1024

/** Accept images explicitly returned with the current answer, never prompt attachments or raw tool output. */
internal fun SessionState.toAnswerPictures(): List<String> = messages.items.asReversed().asSequence()
    .takeWhile { it !is SessionTimelineItem.UserMessage }
    .filterIsInstance<SessionTimelineItem.AgentMessage>()
    .filterNot { it.reasoning }
    .flatMap { it.content.asSequence() }
    .filterIsInstance<SessionContent.Artifact>()
    .filter { it.mimeType?.startsWith("image/") == true }
    .mapNotNull { (it.payload as? SessionContent.Artifact.Payload.Base64)?.data }
    .filter { it.length <= MaxEncodedFrame }
    .distinct().take(MaxIllustrations)
    .mapNotNull { encoded ->
        runCatching { Base64.getDecoder().decode(encoded).toReportPng() }.rethrowCancellation().getOrNull()
    }
    .filter { it.length <= MaxEncodedFrame }
    .toList()

/** Borrow references from the completed session. Never promote an arbitrary tool frame to a report image. */
internal fun SessionState.toArtifactMap(): Map<String, String> = buildMap {
    for (item in messages.items) {
        for (content in item.toVisibleContent()) {
            val resource = content as? SessionContent.Artifact
            val uri = resource?.uri
            val payload = resource?.payload as? SessionContent.Artifact.Payload.Base64
            if (!uri.isNullOrBlank() && payload != null) put(uri, payload.data)
        }
    }
}

private fun SessionTimelineItem.toVisibleContent(): List<SessionContent> = when (this) {
    is SessionTimelineItem.AgentMessage -> if (reasoning) listOf() else content
    is SessionTimelineItem.ToolCall -> {
        if (status != ToolCallStatus.COMPLETED || kind == ToolCallKind.THINK) listOf()
        else output.filterIsInstance<ToolOutput.Content>().map { it.value }
    }
    else -> listOf()
}
