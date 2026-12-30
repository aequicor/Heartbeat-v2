package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.github.aequicor.heartbeat.di.AppCoroutineScope
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import java.lang.reflect.Proxy
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

internal class McpSessionEndpointTest {

    @Test
    fun sessionToolIsPrivateAndReturnsValidationFeedback() = runBlocking {
        val scope = AppCoroutineScope(CoroutineScope(SupervisorJob()))
        val type = McpConfigurationStorage::class.java
        val storage = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, _, _ ->
            error("A session tool must never look up project servers")
        } as McpConfigurationStorage
        val factory = LoopbackMcpProjectEndpointFactoryImpl(scope, storage) { error("Unexpected project binding") }
        val schema = """{"type":"object","properties":{"message":{"type":"string"}},"additionalProperties":false}"""
        val calls = mutableListOf<String>()
        try {
            val endpoint = assertNotNull(factory.openTool("submit", "Validate", schema) { value ->
                calls.add(value)
                if ("message" in value) null else "Missing message"
            })
            val client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
            fun send(method: String, params: String, token: String = endpoint.bearerToken): HttpResponse<String> {
                val body = """{"jsonrpc":"2.0","method":"$method","params":$params,"id":1}"""
                val request = HttpRequest.newBuilder(URI(endpoint.url))
                    .header("Authorization", "Bearer $token")
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build()
                return client.send(request, HttpResponse.BodyHandlers.ofString())
            }
            fun submit(arguments: String): String {
                val response = send("tools/call", """{"name":"submit","arguments":$arguments}""")
                assertEquals(200, response.statusCode(), response.body())
                return Json.parseToJsonElement(response.body()).jsonObject.getValue("result").toString()
            }
            assertEquals(403, send("tools/list", "{}", "invalid").statusCode())
            val list = send("tools/list", "{}").body()
            assertTrue("submit" in list && "additionalProperties" in list, list)
            assertTrue("Missing message" in submit("{}"))
            assertTrue("Accepted" in submit("""{"message":"ok"}"""))
            assertEquals(listOf("{}", """{"message":"ok"}"""), calls)
            endpoint.close()
            assertEquals(403, send("tools/list", "{}").statusCode())
        } finally {
            scope.cancel()
        }
    }
}
