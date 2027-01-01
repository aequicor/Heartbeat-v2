package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.annotations.UnstableApi
import com.agentclientprotocol.model.ContentBlock
import com.agentclientprotocol.model.EmbeddedResourceResource
import com.agentclientprotocol.model.SessionUpdate
import com.agentclientprotocol.model.ToolCallContent
import com.agentclientprotocol.model.ToolCallLocation
import com.agentclientprotocol.model.ToolKind
import com.agentclientprotocol.model.ToolCallStatus as AcpToolStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

@OptIn(UnstableApi::class)
internal class AcpTimeline {

    var items: List<SessionTimelineItem> = listOf()
        private set
    private var messageNumber = 0L
    private var lastMessageId: String? = null
    private var lastRemoteId: String? = null
    private var turnStart = 0

    fun userPrompt(text: String) {
        turnStart = items.size
        items = items + SessionTimelineItem.UserMessage(nextId(), listOf(SessionContent.Text(text)))
        breakMessage()
    }

    fun userChunk(update: SessionUpdate.UserMessageChunk) {
        val last = items.lastOrNull() as? SessionTimelineItem.UserMessage
        val remoteId = update.messageId?.value
        val value = update.content.toSessionContent()
        if (last != null && continueMessage(last.id, remoteId)) {
            items = items.dropLast(1) + last.copy(content = last.content.append(value))
        } else {
            val id = nextId()
            items = items + SessionTimelineItem.UserMessage(id, listOf(value))
            rememberMessage(id, remoteId)
        }
    }

    fun agentChunk(content: ContentBlock, remoteId: String?, reasoning: Boolean = false): SessionTimelineItem.AgentMessage {
        val last = items.lastOrNull() as? SessionTimelineItem.AgentMessage
        val value = content.toSessionContent()
        if (last != null && last.reasoning == reasoning && continueMessage(last.id, remoteId)) {
            val merged = last.copy(content = last.content.append(value))
            items = items.dropLast(1) + merged
            return merged
        }
        val id = nextId()
        val message = SessionTimelineItem.AgentMessage(id, listOf(value), reasoning)
        items = items + message
        rememberMessage(id, remoteId)
        return message
    }

    fun directedMessage(messageId: String, content: List<ContentBlock>, fromChild: Boolean, append: Boolean) {
        val id = "session-message-$messageId"
        val index = items.indexOfFirst { it.id == id }
        val current = items.getOrNull(index)
        val values = content.map(ContentBlock::toSessionContent)
        val message = when {
            current is SessionTimelineItem.AgentMessage -> current.copy(
                content = if (append) values.fold(current.content) { parts, value -> parts.append(value) } else values,
            )
            current is SessionTimelineItem.UserMessage -> current.copy(
                content = if (append) values.fold(current.content) { parts, value -> parts.append(value) } else values,
            )
            fromChild -> SessionTimelineItem.AgentMessage(id, values)
            else -> SessionTimelineItem.UserMessage(id, values)
        }
        if (index < 0) items = items + message else items = items.toMutableList().apply { set(index, message) }
        breakMessage()
    }

    fun plan(entries: List<String>) {
        val text = entries.joinToString("\n") { "- $it" }
        val item = SessionTimelineItem.AgentMessage(nextId(), listOf(SessionContent.Text("План\n$text")), reasoning = true)
        items = items + item
        breakMessage()
    }

    fun toolCall(update: SessionUpdate.ToolCall): SessionTimelineItem.ToolCall =
        updateTool(
            update.toolCallId.value, update.title, update.status, update.content, update.kind,
            update.rawInput, update.locations.takeIf { it.isNotEmpty() }, update._meta,
        )

    fun toolCallUpdate(update: SessionUpdate.ToolCallUpdate): SessionTimelineItem.ToolCall =
        updateTool(
            update.toolCallId.value, update.title, update.status, update.content, update.kind,
            update.rawInput, update.locations, update._meta,
        )

    fun cancelTools() {
        items = items.mapIndexed { index, item ->
            if (index >= turnStart && item is SessionTimelineItem.ToolCall && item.status in RunningToolStatuses) {
                item.copy(status = ToolCallStatus.CANCELLED)
            } else {
                item
            }
        }
    }

    fun breakMessage() {
        lastMessageId = null
        lastRemoteId = null
    }

    @Suppress("CyclomaticComplexMethod") // A partial update retains every omitted field of the same tool call.
    private fun updateTool(
        toolId: String,
        title: String?,
        status: AcpToolStatus?,
        output: List<ToolCallContent>?,
        kind: ToolKind?,
        rawInput: JsonElement?,
        locations: List<ToolCallLocation>?,
        meta: JsonElement?,
    ): SessionTimelineItem.ToolCall {
        val id = "tool-$toolId"
        val index = items.indexOfFirst { it.id == id }
        val old = items.getOrNull(index) as? SessionTimelineItem.ToolCall
        val toolTitle = title ?: old?.title ?: toolId
        val toolKind = kind?.toEngineKind() ?: old?.kind
        // A supplied rawInput replaces the previous value. Omission and null keep it.
        val hasInput = rawInput != null && rawInput != JsonNull
        val toolStatus = status?.toEngineStatus() ?: old?.status ?: ToolCallStatus.PENDING
        // Keep opaque rawOutput private. Codex sends terminal updates independently of ACP content.
        val reported = output?.map(ToolCallContent::toToolOutput) ?: old?.output.orEmpty()
        val tool = SessionTimelineItem.ToolCall(
            id,
            toolTitle,
            toolStatus,
            reported,
            toolKind,
            command = if (hasInput) rawInput.stringField("command") else old?.command,
            paths = locations?.map { it.path }?.distinct() ?: old?.paths.orEmpty(),
            inputPath = when {
                toolKind != ToolCallKind.READ -> null
                hasInput -> rawInput.stringField("path") ?: rawInput.stringField("file_path")
                else -> old?.inputPath
            },
            workingDirectory = if (hasInput) {
                rawInput.stringField("workdir") ?: rawInput.stringField("cwd")
            } else old?.workingDirectory,
            searchPattern = if (hasInput) searchPattern(rawInput, toolKind) else old?.searchPattern,
            timeoutMillis = if (hasInput) rawInput.timeoutMillis() else old?.timeoutMillis,
        ).withTerminalOutput(toolId, meta, old)
        if (old == null) {
            breakMessage()
            items = items + tool
        } else {
            items = items.toMutableList().apply { set(index, tool) }
        }
        return tool
    }

    private fun continueMessage(id: String, remoteId: String?): Boolean {
        if (lastMessageId != id) return false
        if (remoteId == null) return true
        val knownId = lastRemoteId
        if (knownId != null && knownId != remoteId) return false
        lastRemoteId = remoteId
        return true
    }

    private fun rememberMessage(id: String, remoteId: String?) {
        lastMessageId = id
        lastRemoteId = remoteId
    }

    private fun nextId(): String = "message-${++messageNumber}"

    private companion object {
        val RunningToolStatuses = setOf(ToolCallStatus.PENDING, ToolCallStatus.IN_PROGRESS)
    }
}

private fun JsonElement?.stringField(name: String): String? =
    textField(name)?.takeIf { it.isNotBlank() }

// Search providers use different names for the public query. Never forward the raw payload.
private fun searchPattern(input: JsonElement?, kind: ToolCallKind?): String? {
    val pattern = input.stringField("pattern")
    if (pattern != null || kind != ToolCallKind.SEARCH || input !is JsonObject) return pattern
    val action = input["action"] as? JsonObject ?: input
    val queries = (action["queries"] ?: action["search_query"]) as? JsonArray
    return queries?.mapNotNull { query ->
        (query as? JsonPrimitive)?.takeIf { it.isString }?.content ?: query.stringField("q")
    }
        ?.filter(String::isNotBlank)?.takeIf { it.isNotEmpty() }?.joinToString(" · ")
        ?: action.stringField("query") ?: action.stringField("q") ?: action.stringField("search_query")
        ?: action.stringField("url")
}

private fun JsonElement?.textField(name: String): String? =
    ((this as? JsonObject)?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content

// Agents name the limit differently and count it in seconds or in milliseconds. A bare number below a
// second cannot bound a tool, so it is read as seconds.
private fun JsonElement.timeoutMillis(): Long? {
    val field = (this as? JsonObject)?.entries?.firstOrNull { (name, value) ->
        name.startsWith("timeout", ignoreCase = true) && value is JsonPrimitive
    } ?: return null
    val name = field.key.lowercase()
    val value = field.value as JsonPrimitive
    val number = value.longOrNull ?: value.takeIf { it.isString }?.content?.trim()?.toLongOrNull()
    val millis = when {
        number == null -> null
        "sec" in name -> number * MillisPerSecond
        "ms" !in name && "milli" !in name && number < MillisPerSecond -> number * MillisPerSecond
        else -> number
    }
    return millis?.takeIf { it > 0 }
}

private const val MillisPerSecond = 1_000L

private fun List<SessionContent>.append(content: SessionContent): List<SessionContent> {
    val last = lastOrNull()
    return if (last is SessionContent.Text && content is SessionContent.Text) {
        dropLast(1) + SessionContent.Text(last.text + content.text)
    } else {
        this + content
    }
}

private fun ContentBlock.toSessionContent(): SessionContent = when (this) {
    is ContentBlock.Text -> SessionContent.Text(text)
    is ContentBlock.Image -> SessionContent.Artifact(uri, mimeType, SessionContent.Artifact.Payload.Base64(data))
    is ContentBlock.Audio -> SessionContent.Artifact(null, mimeType, SessionContent.Artifact.Payload.Base64(data))
    is ContentBlock.ResourceLink -> SessionContent.Resource(uri, mimeType, title ?: name)
    is ContentBlock.Resource -> when (val value = resource) {
        is EmbeddedResourceResource.TextResourceContents ->
            SessionContent.Artifact(value.uri, value.mimeType, SessionContent.Artifact.Payload.Text(value.text))
        is EmbeddedResourceResource.BlobResourceContents ->
            SessionContent.Artifact(value.uri, value.mimeType, SessionContent.Artifact.Payload.Base64(value.blob))
    }
}

private fun ToolCallContent.toToolOutput(): ToolOutput = when (this) {
    is ToolCallContent.Content -> ToolOutput.Content(content.toSessionContent())
    is ToolCallContent.Diff -> ToolOutput.Diff(path, oldText, newText)
    is ToolCallContent.Terminal -> ToolOutput.Terminal(terminalId)
}

private fun AcpToolStatus.toEngineStatus(): ToolCallStatus = when (this) {
    AcpToolStatus.PENDING -> ToolCallStatus.PENDING
    AcpToolStatus.IN_PROGRESS -> ToolCallStatus.IN_PROGRESS
    AcpToolStatus.COMPLETED -> ToolCallStatus.COMPLETED
    AcpToolStatus.FAILED -> ToolCallStatus.FAILED
}

private fun ToolKind.toEngineKind(): ToolCallKind = when (this) {
    ToolKind.READ -> ToolCallKind.READ
    ToolKind.EDIT -> ToolCallKind.EDIT
    ToolKind.DELETE -> ToolCallKind.DELETE
    ToolKind.MOVE -> ToolCallKind.MOVE
    ToolKind.SEARCH -> ToolCallKind.SEARCH
    ToolKind.EXECUTE -> ToolCallKind.EXECUTE
    ToolKind.THINK -> ToolCallKind.THINK
    ToolKind.FETCH -> ToolCallKind.FETCH
    ToolKind.SWITCH_MODE -> ToolCallKind.SWITCH_MODE
    ToolKind.OTHER -> ToolCallKind.OTHER
}
