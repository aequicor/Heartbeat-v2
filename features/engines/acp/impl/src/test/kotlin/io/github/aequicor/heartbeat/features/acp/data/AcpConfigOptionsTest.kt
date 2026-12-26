package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.model.NewSessionResponse
import com.agentclientprotocol.model.SessionId
import com.agentclientprotocol.model.SessionUpdate
import com.agentclientprotocol.protocol.Protocol
import com.agentclientprotocol.rpc.ACPJson
import com.agentclientprotocol.rpc.TransportFrame
import com.agentclientprotocol.transport.CloseListener
import com.agentclientprotocol.transport.ErrorListener
import com.agentclientprotocol.transport.FrameListener
import com.agentclientprotocol.transport.Transport
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

class AcpConfigOptionsTest {

    // The settings under test never reach the transport, so the protocol needs no dispatcher.
    private val protocol = Protocol(CoroutineScope(EmptyCoroutineContext), IdleTransport())

    private val zcode = mapOf(
        "builtin:zai-coding-plan" to "Z.AI Individual Coding Plan",
        "zai-standard-api" to "hard-work",
    )

    @Test
    fun zcodeModelsStandUnderTheirProvider() {
        val settings = settings(
            sessionLine(
                modelOption(
                    current = model(Plan, "GLM-5.4"),
                    choices = listOf(
                        choice(model(Plan, "GLM-5.4")),
                        choice(model(Plan, "GLM-5.3")),
                        choice(model(Plan, "GLM-5.3-Flash")),
                    ),
                    meta = zcodeMeta(zcode, current = "builtin:zai-coding-plan"),
                ),
            ),
        )

        val choices = requireNotNull(settings.model).choices
        assertEquals(
            listOf(model(Plan, "GLM-5.4"), model(Plan, "GLM-5.3"), model(Plan, "GLM-5.3-Flash")),
            choices.map { it.id },
        )
        assertEquals(listOf("GLM-5.4", "GLM-5.3", "GLM-5.3-Flash"), choices.map { it.name })
        assertEquals(List(3) { Plan }, choices.map { it.group })
        assertEquals(List(3) { "Z.AI Individual Coding Plan" }, choices.map { it.groupName })
        assertEquals(model(Plan, "GLM-5.4"), settings.model?.current)
        assertTrue(requireNotNull(settings.reasoning).choices.all { it.group == null && it.groupName == null })
    }

    @Test
    fun qualifiedLabelsDropTheProviderThatTheHeaderAlreadyNames() {
        val settings = settings(
            sessionLine(
                modelOption(
                    current = model(Work, "glm-5.3-flashx"),
                    choices = listOf(
                        choice(model(Plan, "GLM-5.4"), "Z.AI Individual Coding Plan › GLM-5.4"),
                        choice(model(Plan, "GLM-5.3")),
                        choice(model(Work, "GLM-5.4"), "hard-work › GLM-5.4"),
                        choice(model(Work, "glm-5.3-flashx"), "hard-work › glm-5.3-flashx"),
                    ),
                    meta = zcodeMeta(zcode, current = "zai-standard-api"),
                ),
            ),
        )

        val choices = requireNotNull(settings.model).choices
        assertEquals(
            listOf(
                model(Plan, "GLM-5.4"),
                model(Plan, "GLM-5.3"),
                model(Work, "GLM-5.4"),
                model(Work, "glm-5.3-flashx"),
            ),
            choices.map { it.id },
        )
        assertEquals(listOf("GLM-5.4", "GLM-5.3", "GLM-5.4", "glm-5.3-flashx"), choices.map { it.name })
        assertEquals(listOf(Plan, Plan, Work, Work), choices.map { it.group })
        assertEquals(
            listOf("Z.AI Individual Coding Plan", "Z.AI Individual Coding Plan", "hard-work", "hard-work"),
            choices.map { it.groupName },
        )
    }

    @Test
    fun accountProviderIsNamedWhileAnotherProviderIsCurrent() {
        val settings = settings(
            sessionLine(
                modelOption(
                    current = model(Work, "GLM-5.4"),
                    choices = listOf(
                        choice(model("account:zai-start-plan", "GLM-5.3")),
                        choice(model(Work, "GLM-5.4"), "hard-work › GLM-5.4"),
                    ),
                    meta = zcodeMeta(
                        mapOf("builtin:zai-start-plan" to "Start Plan", "zai-standard-api" to "hard-work"),
                        current = "zai-standard-api",
                    ),
                ),
            ),
        )

        val choices = requireNotNull(settings.model).choices
        assertEquals(listOf("account:zai-start-plan", Work), choices.map { it.group })
        assertEquals(listOf("Start Plan", "hard-work"), choices.map { it.groupName })
        assertEquals(listOf("GLM-5.3", "GLM-5.4"), choices.map { it.name })
    }

    @Test
    fun unqualifiedChoiceKeepsTheListFlat() {
        val meta = zcodeMeta(zcode, current = "builtin:zai-coding-plan")
        val choices = listOf(choice(model(Plan, "GLM-5.4")), choice("GLM-5.3"))

        val line = sessionLine(modelOption(model(Plan, "GLM-5.4"), choices, meta))

        assertEquals(line, withSupportedConfigOptions(line))
        assertTrue(requireNotNull(settings(line).model).choices.all { it.group == null && it.groupName == null })
    }

    @Test
    fun choicesWithoutBridgeMetadataStayFlat() {
        val choices = listOf(choice(model(Plan, "GLM-5.4")), choice(model(Plan, "GLM-5.3")))

        val line = sessionLine(modelOption(model(Plan, "GLM-5.4"), choices))

        assertEquals(line, withSupportedConfigOptions(line))
        assertTrue(requireNotNull(settings(line).model).choices.all { it.group == null && it.groupName == null })
    }

    @Test
    fun groupsOfAnotherAgentPassThrough() {
        val line = sessionLine(
            buildJsonObject {
                put("id", "model")
                put("name", "Model")
                put("category", "model")
                put("type", "select")
                put("currentValue", "opus")
                put("options", JsonArray(listOf(group("account", "Account", choice("opus", "Opus")))))
            },
        )

        assertEquals(line, withSupportedConfigOptions(line))
        val choice = requireNotNull(settings(line).model).choices.single()
        assertEquals("account", choice.group)
        assertEquals("Account", choice.groupName)
    }

    @Test
    fun optionUpdatesAreGroupedAsWell() {
        val option = modelOption(
            model(Plan, "GLM-5.4"),
            listOf(choice(model(Plan, "GLM-5.4"))),
            zcodeMeta(zcode, current = "builtin:zai-coding-plan"),
        )
        val line = buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", "session/update")
            putJsonObject("params") {
                put("sessionId", "session")
                putJsonObject("update") {
                    put("sessionUpdate", "config_option_update")
                    put("configOptions", JsonArray(listOf(option)))
                }
            }
        }.toString()

        val update = Json.parseToJsonElement(withSupportedConfigOptions(line)).jsonObject
            .getValue("params").jsonObject.getValue("update")
        val options = ACPJson.decodeFromJsonElement(SessionUpdate.serializer(), update)
            as SessionUpdate.ConfigOptionUpdate
        val configuration = AcpSessionSettings(SessionId("session"), protocol, Any()) {}
        configuration.update(options.configOptions)

        assertEquals("Z.AI Individual Coding Plan", configuration.current.model?.choices?.single()?.groupName)
    }

    private fun settings(line: String): SessionSettings {
        val result = Json.parseToJsonElement(withSupportedConfigOptions(line)).jsonObject.getValue("result")
        val response = ACPJson.decodeFromJsonElement(NewSessionResponse.serializer(), result)
        return AcpSessionSettings(SessionId("session"), protocol, Any()) {}.also { it.initialize(response) }.current
    }

    private class IdleTransport : Transport {
        override val state = MutableStateFlow(Transport.State.CREATED)
        override fun start() = Unit
        override fun send(frame: TransportFrame) = Unit
        override fun onFrame(handler: FrameListener) = Unit
        override fun onError(handler: ErrorListener) = Unit
        override fun onClose(handler: CloseListener) = Unit
        override fun close() = Unit
    }

    private companion object {
        const val Plan = "account:zai-individual-coding-plan"
        const val Work = "zai-standard-api"

        fun model(provider: String, id: String) = "$provider\\$id"

        // The bridge labels a choice with the bare model id unless another provider ships the same id.
        fun choice(value: String, name: String = value.substringAfter('\\')) = buildJsonObject {
            put("value", value)
            put("name", name)
        }

        fun group(id: String, name: String, vararg choices: JsonObject) = buildJsonObject {
            put("group", id)
            put("name", name)
            put("options", JsonArray(choices.toList()))
        }

        fun modelOption(current: String, choices: List<JsonObject>, meta: JsonObject? = null) = buildJsonObject {
            put("id", "model")
            put("name", "Model")
            put("category", "model")
            put("type", "select")
            put("currentValue", current)
            put("options", JsonArray(choices))
            meta?.let { putJsonObject("_meta") { put("zcode", it) } }
        }

        fun zcodeMeta(names: Map<String, String>, current: String? = null) = buildJsonObject {
            putJsonArray("providers") {
                names.forEach { (id, name) ->
                    add(buildJsonObject { put("id", id); put("name", name); put("selectable", true) })
                }
            }
            current?.let { put("currentProviderId", it) }
        }

        /** The wire shape of a `session/new` reply: the model option followed by a thought level one. */
        fun sessionLine(model: JsonObject): String = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", 1)
            putJsonObject("result") {
                put("sessionId", "session")
                put(
                    "configOptions",
                    JsonArray(
                        listOf(
                            model,
                            buildJsonObject {
                                put("id", "thought")
                                put("name", "Thought Level")
                                put("category", "thought_level")
                                put("type", "select")
                                put("currentValue", "max")
                                put("options", JsonArray(listOf(choice("low"), choice("high"), choice("max"))))
                            },
                        ),
                    ),
                )
            }
        }.toString()
    }
}
