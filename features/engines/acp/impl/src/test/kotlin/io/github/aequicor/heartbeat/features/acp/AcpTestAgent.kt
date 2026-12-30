package io.github.aequicor.heartbeat.features.acp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** A subprocess fixture that validates ACP messages independently of the client's SDK types. */
internal object AcpTestAgent {
    private const val Session = "test-session"
    private const val Child = "child-session"
    private const val PermissionId = "permission"

    @JvmStatic
    fun main(args: Array<String>) {
        val profile = args.single()
        System.`in`.bufferedReader(Charsets.UTF_8).use { reader ->
            runAgent(reader.lineSequence(), profile)
        }
    }

    private fun runAgent(lines: Sequence<String>, profile: String) {
        var promptId: JsonElement? = null
        var cancelled = false
        for (line in lines) {
            val message = Json.parseToJsonElement(line).jsonObject
            val id = message["id"]
            val params = message["params"]?.jsonObject
            when (message["method"]?.jsonPrimitive?.content) {
                "initialize" -> initialize(id, params, profile)
                "session/new" -> {
                    if (profile == "submission") {
                        val servers = params?.get("mcpServers") as JsonArray
                        val server = servers.single().jsonObject
                        check(server.getValue("url") == JsonPrimitive("http://127.0.0.1:12345/mcp/turn"))
                        check("Bearer test-token" in server.getValue("headers").toString())
                    }
                    reply(id, """{"sessionId":"$Session"}""")
                }
                "session/load" -> {
                    check(profile == "default" || profile == "subagents")
                    check(params?.get("sessionId") == JsonPrimitive(Session))
                    chunk("user_message_chunk", "older")
                    chunk("agent_message_chunk", "reply")
                    if (profile == "subagents") {
                        announce("running")
                        update("""{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"Recovered child answer"}}""", Child)
                    }
                    reply(id, "{}")
                }
                "session/resume", "session/close" -> {
                    check(profile == "resume")
                    check(params?.get("sessionId") == JsonPrimitive(Session))
                    reply(id, "{}")
                }
                "session/list" -> list(id, checkNotNull(params))
                "session/prompt" -> {
                    check(params?.get("sessionId") == JsonPrimitive(Session))
                    if (params.toString().contains("exit")) return
                    if (profile == "stops") {
                        val prompt = params.getValue("prompt") as JsonArray
                        val reason = prompt.first().jsonObject.getValue("text")
                        chunk("agent_thought_chunk", "Thinking...")
                        reply(id, """{"stopReason":$reason}""")
                    } else if (profile == "questions") {
                        promptId = id
                        cancelled = false
                        val prompt = params.getValue("prompt") as JsonArray
                        askQuestions(prompt.first().jsonObject.getValue("text").jsonPrimitive.content)
                    } else if (profile == "images") {
                        respondToImagePrompt(id, checkNotNull(params))
                    } else {
                        check(params.toString().contains("hello"))
                        promptId = id
                        cancelled = false
                        val toolSession = if (profile == "subagents") Child else Session
                        if (profile == "subagents") {
                            announce("running")
                            update("""{"sessionUpdate":"session_message","messageId":"delegate","senderSessionId":"$Session","recipientSessionId":"$Child","content":[{"type":"text","text":"Child task"}]}""", Child)
                            update("""{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"Child started"}}""", Child)
                        }
                        chunk("agent_message_chunk", "Hel")
                        chunk("agent_message_chunk", "lo")
                        val tool = """{"sessionUpdate":"tool_call","toolCallId":"bash","title":"Bash"}"""
                        update(tool, toolSession)
                        emit(
                            """{"jsonrpc":"2.0","id":"$PermissionId","method":"session/request_permission","params":""" +
                                """{"sessionId":"$toolSession","toolCall":{"toolCallId":"bash"},"options":[""" +
                                """{"optionId":"allow","name":"Allow once","kind":"allow_once"}]}}""",
                        )
                    }
                }
                "session/cancel" -> cancelled = true
                null -> {
                    check(id == JsonPrimitive(PermissionId))
                    if (profile == "questions") {
                        val result = message.getValue("result").jsonObject
                        chunk("agent_message_chunk", result.toString())
                        val reason = if (cancelled) "cancelled" else "end_turn"
                        reply(promptId, """{"stopReason":"$reason"}""")
                        continue
                    }
                    check("answers" !in message.getValue("result").jsonObject)
                    val outcome = message.getValue("result").jsonObject.getValue("outcome").jsonObject
                    val reason = if (cancelled) {
                        check(outcome["outcome"] == JsonPrimitive("cancelled"))
                        "cancelled"
                    } else {
                        check(outcome["optionId"] == JsonPrimitive("allow"))
                        if (profile == "subagents") {
                            update("""{"sessionUpdate":"tool_call_update","toolCallId":"bash","status":"completed"}""", Child)
                            update("""{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"Child finished"}}""", Child)
                            announce("idle")
                        } else {
                            update("""{"sessionUpdate":"tool_call_update","toolCallId":"bash","status":"completed"}""")
                        }
                        "end_turn"
                    }
                    reply(promptId, """{"stopReason":"$reason"}""")
                }
                "$/cancel_request" -> Unit
                else -> error("Unexpected ACP message: $message")
            }
        }
    }

    private fun askQuestions(mode: String) {
        val single = """{"question":"Platform?","header":"Target","options":[{"label":"Desktop"},""" +
            """{"label":"Mobile","description":"Android and iOS"}],"multiSelect":false}"""
        val multi = """{"question":"Themes?","options":[{"label":"Light"},{"label":"Dark"}],"multiSelect":true}"""
        val fields = if (mode == "multiple") "[$single,$multi]" else "[$single]"
        val meta = if (mode == "raw") """{"toolName":"ask_user_question"}""" else
            """{"toolName":"ask_user_question","qwenInteractionKind":"user_question","qwenQuestions":$fields}"""
        val raw = if (mode == "raw") ""","rawInput":{"questions":$fields}""" else ""
        val title = if (mode == "multiple") "Ask user 2 questions" else "Ask user 1 question"
        update("""{"sessionUpdate":"tool_call","toolCallId":"ask","kind":"think","title":"$title"}""")
        emit(
            """{"jsonrpc":"2.0","id":"$PermissionId","method":"session/request_permission","params":""" +
                """{"sessionId":"$Session","toolCall":{"toolCallId":"ask","kind":"think","title":"$title",""" +
                """"_meta":$meta$raw},"options":[""" +
                """{"optionId":"proceed_once","name":"Allow","kind":"allow_once"},""" +
                """{"optionId":"cancel","name":"Reject","kind":"reject_once"}]}}""",
        )
    }

    private fun respondToImagePrompt(id: JsonElement?, params: JsonObject) {
        val blocks = params.getValue("prompt") as JsonArray
        check(blocks.any { it.jsonObject["type"] == JsonPrimitive("image") })
        val text = blocks.first().jsonObject.getValue("text").jsonPrimitive.content
        val code = when (text) {
            "invalid" -> -32602
            "cancelled" -> -32800
            "admitted", "unknown" -> -32603
            else -> null
        }
        if (code != null) {
            if (text == "admitted") chunk("agent_message_chunk", "Initial response")
            val error = """{"code":$code,"message":"turn failed: 429: test"}"""
            emit("""{"jsonrpc":"2.0","id":$id,"error":$error}""")
        } else {
            val answer = if (text == "marker") {
                "Unsupported image file: image/png. This model does not support image input."
            } else {
                "The stripe is green"
            }
            chunk("agent_message_chunk", answer)
            reply(id, """{"stopReason":"end_turn"}""")
        }
    }

    private fun initialize(id: JsonElement?, params: JsonObject?, profile: String) {
        check(params?.get("protocolVersion") == JsonPrimitive(1))
        check(params["clientCapabilities"]?.jsonObject?.get("subagents") == buildJsonObject {})
        val capabilities = when (profile) {
            "minimal" -> "{}"
            "submission" -> """{"mcpCapabilities":{"http":true}}"""
            "resume" -> """{"sessionCapabilities":{"list":{},"resume":{},"close":{}}}"""
            "images" -> """{"promptCapabilities":{"image":true,"embeddedContext":true}}"""
            else -> """{"loadSession":true,"sessionCapabilities":{"list":{}}}"""
        }
        reply(id, """{"protocolVersion":1,"agentCapabilities":$capabilities}""")
    }

    private fun list(id: JsonElement?, params: JsonObject) {
        val second = params["cursor"] == JsonPrimitive("second")
        val session = buildJsonObject {
            put("sessionId", if (second) "other-session" else Session)
            put("cwd", params.getValue("cwd"))
            put("title", "Test session ${ProcessHandle.current().pid()}")
        }
        val result = buildJsonObject {
            put("sessions", JsonArray(listOf(session)))
            if (!second) put("nextCursor", "second")
        }
        reply(id, result.toString())
    }

    private fun chunk(kind: String, text: String) =
        update("""{"sessionUpdate":"$kind","content":{"type":"text","text":${JsonPrimitive(text)}}}""")

    private fun announce(state: String) =
        update("""{"sessionUpdate":"subagent_update","sessionId":"$Child","title":"Child investigator","state":{"state":"$state"}}""")

    private fun update(update: String, sessionId: String = Session) =
        emit("""{"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"$sessionId","update":$update}}""")

    private fun reply(id: JsonElement?, result: String) =
        emit("""{"jsonrpc":"2.0","id":${checkNotNull(id)},"result":$result}""")

    private fun emit(line: String) {
        println(line)
        System.out.flush()
    }
}
