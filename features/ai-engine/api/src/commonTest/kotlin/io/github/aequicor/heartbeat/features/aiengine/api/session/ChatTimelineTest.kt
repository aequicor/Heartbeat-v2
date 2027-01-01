package io.github.aequicor.heartbeat.features.aiengine.api.session

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import kotlin.test.Test
import kotlin.test.assertEquals

class ChatTimelineTest {
    @Test
    fun keepsSourceAndMasksOnlyValues() {
        val code = "rg \"token\" src\n" + "a".repeat(380) + "\ncat <<EOF\nline\nEOF"
        assertEquals(code, code.maskCommandSecrets())
        for ((input, expected) in listOf(
            "git -c http.extraHeader='Authorization: Bearer xyz' status" to
                "git -c http.extraHeader='Authorization: Bearer [скрыто]' status",
            "curl --api-key=abc --retry 2" to "curl --api-key=[скрыто] --retry 2",
            "curl -H 'Cookie: a=1; b=2' --retry 2" to "curl -H 'Cookie: [скрыто]' --retry 2",
            "curl https://user:pass@host/path?token=abcd&n=1" to
                "curl https://user:[скрыто]@host/path?token=[скрыто]&n=1",
            "run --password 'a b' --verbose" to "run --password '[скрыто]' --verbose",
            "echo '{\"secret\":\"a b\"}'" to "echo '{\"secret\":\"[скрыто]\"}'",
            "\$env:API_KEY=\"abc\"; rg token src" to "\$env:API_KEY=\"[скрыто]\"; rg token src",
            "cat <<EOF\n-----BEGIN PRIVATE KEY-----\nabc\n-----END PRIVATE KEY-----\nEOF" to
                "cat <<EOF\n[скрыто]\nEOF",
        )) {
            val item = ToolCall("cmd", "shell", ToolCallStatus.COMPLETED, kind = ToolCallKind.EXECUTE, command = input)
            assertEquals(expected, item.chatCommand())
        }
    }

    @Test
    fun searchKeepsQueryAndPublicResultLinks() {
        val resource = SessionContent.Resource("https://example.org/docs?token=value", null, "Docs")
        val item = ToolCall("s", "Search for 'dropdown' in src", ToolCallStatus.COMPLETED,
            kind = ToolCallKind.SEARCH, output = listOf(ToolOutput.Content(resource)))
        assertEquals("dropdown", item.chatSearchQuery())
        assertEquals(listOf("https://example.org/docs"), item.chatSearchLinks())
    }
}
