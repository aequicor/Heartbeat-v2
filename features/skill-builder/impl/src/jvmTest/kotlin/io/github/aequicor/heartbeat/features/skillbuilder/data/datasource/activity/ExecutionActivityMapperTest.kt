package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.AgentMessage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExecutionActivityMapperTest {

    @Test
    fun ripgrepExclusionIsNotTheSearchTermOrTheCauseOfFailure() {
        val command = "rg --files --hidden -g '!**/.git/**' -g '*.png' -g '*.log' -g '!**/caches/**' -g 'AGENTS.md'"
        val reason = "rg : Имя rg не распознано как имя командлета"
        val tool = ToolCall(
            "search", command, ToolCallStatus.FAILED, kind = ToolCallKind.EXECUTE,
            output = listOf(ToolOutput.Content(SessionContent.Text(reason))),
        )
        val event = tool.activity(null, "C:/project", "Оценка")
        assertEquals("Ошибка · поиск файлов (rg)", event.title)
        assertEquals("$ $command\n$reason", event.detail)
        val success = tool.copy(status = ToolCallStatus.COMPLETED, output = emptyList())
        assertEquals("Выполнил поиск файлов (rg)", success.activity(null, "C:/project", "Оценка").title)
    }

    @Test
    fun gradleInvocationSurvivesPowerShellEnvironmentSetupWithoutExposingValues() {
        val script = "\$env:JAVA_HOME='C:\\Tools\\jdk 21'; \$env:GRADLE_USER_HOME='C:\\Users\\Alice\\.gradle'; " +
            "\$env:JAVA_TOOL_OPTIONS='-Duser.home=private;-Dtoken=confidential'; .\\gradlew.bat :desktopApp:test --offline"
        val error = "java.nio.file.AccessDeniedException: C:\\.skiko"
        val tool = ToolCall(
            "id", script, ToolCallStatus.FAILED, kind = ToolCallKind.EXECUTE,
            output = listOf(ToolOutput.Command("", error, 1)),
        )
        val event = tool.activity(null, "C:/project", "Исполнение")
        assertEquals("Ошибка · .\\gradlew.bat :desktopApp:test --offline", event.title)
        assertEquals("$ .\\gradlew.bat :desktopApp:test --offline\nКод выхода · 1\n$error", event.detail)
        val running = tool.copy(command = script, status = ToolCallStatus.IN_PROGRESS, output = emptyList())
        assertEquals("Запускает .\\gradlew.bat :desktopApp:test --offline", running.activity(null, "", "").title)
    }

    @Test
    fun credentialsInTheCommandOrUnfinishedAssignmentsRemainHidden() {
        for (command in listOf(
            "\$env:JAVA_HOME='tools'; .\\gradlew.bat -Ppassword=verySensitiveDetail",
            "\$env:JAVA_TOOL_OPTIONS='unterminated; privateValue",
            "\$env:MY_SECRET='privateValue'; .\\gradlew.bat :desktopApp:test",
        )) {
            assertEquals("[скрыто]", command.activityCommand("C:/test"))
        }
    }

    @Test
    fun toolDiagnosticsIncludeJdkAndMissingCommandErrors() {
        for (message in listOf(
            "java.lang.InternalError: Error loading java.security file",
            "rg : Имя rg не распознано как имя командлета",
            "Get-ChildItem : Отказано в доступе по пути C:\\Programs",
            "FullyQualifiedErrorId : DirUnauthorizedAccessError,Microsoft.PowerShell.Commands.GetChildItemCommand",
        )) {
            val error = ToolOutput.Content(SessionContent.Text(message))
            val tool = ToolCall("id", "tool", ToolCallStatus.FAILED, output = listOf(error))
            assertEquals(message, tool.activityOutput())
        }
    }

    @Test
    fun windowsCommandShowsTheOperationAndKeepsItsPathOnlyInDetails() {
        val path = """C:\\Program Files\\WindowsApps\\OpenAI.CodexPrimaryRuntime.v26\\native\\pwsh.exe"""
        val command = "\"$path\" -Command Get-ChildItem -Path shared"
        val tool = ToolCall("id", command, ToolCallStatus.COMPLETED, kind = ToolCallKind.EXECUTE)
        val event = tool.activity(null, "C:/project", "Гипотезы")
        assertEquals("Посмотрел список файлов", event.title)
        assertTrue("CodexPrimaryRuntime" in event.detail)
        val other = tool.copy(command = "$path -Command Write-Output ok")
        assertEquals("Выполнил команду PowerShell", other.activity(null, "C:/project", "Гипотезы").title)
    }

    @Test
    fun skipsReasoningMarkersButKeepsCommandsAndToolDiagnostics() {
        val rows = mutableListOf<Activity>()
        val mapper = ExecutionActivityMapper("run", "Оценка", "/project", { false }, rows::add)
        val marker = ToolCall("a", "thinking", ToolCallStatus.FAILED)
        val items = listOf(
            marker,
            marker.copy(id = "b", kind = ToolCallKind.THINK),
            marker.copy(id = "c", kind = ToolCallKind.OTHER, title = " Thinking "),
        )
        val window = MessageWindow(items, MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
        val state = SessionState(SessionStatus.Running, window)
        mapper.observe(state, listOf())
        assertTrue(rows.isEmpty())

        val actions = listOf(
            marker.copy(kind = ToolCallKind.EXECUTE, command = "thinking"),
            marker.copy(id = "d", output = listOf(ToolOutput.Command("", "error: test", 1))),
            marker.copy(id = "e", title = "thinking helper"),
        )
        mapper.finish(state.copy(messages = window.copy(items = actions)), "done")
        assertEquals(3, rows.size)
        assertTrue(rows.all { it.status == "failed" })
        assertTrue(rows.any { "error: test" in it.detail })
    }

    @Test
    fun keepsEvaluatorReasoningAndStructuredFinalOutput() {
        val rows = mutableListOf<Activity>()
        val mapper = ExecutionActivityMapper("run", "Оценка", "/project", { false }, rows::add)
        val reasoning = AgentMessage(
            "reason", listOf(SessionContent.Text("Проверяю критерий 1")), reasoning = true,
        )
        val output = AgentMessage(
            "reply", listOf(SessionContent.Text("""{"rows":[{"criterion":1}]}""")),
        )
        val window = MessageWindow(listOf(reasoning, output), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
        val state = SessionState(SessionStatus.Running, window)

        mapper.observe(state, listOf())

        assertTrue(rows.any { it.kind == "reasoning" && it.title.contains("Проверяю критерий 1") })
        assertTrue(rows.any { it.kind == "message" && """{"rows":[{"criterion":1}]}""" == it.title })
    }
}
