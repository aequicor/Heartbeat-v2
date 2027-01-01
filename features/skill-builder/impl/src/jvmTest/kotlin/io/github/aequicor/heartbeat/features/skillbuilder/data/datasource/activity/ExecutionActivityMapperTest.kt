package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.AgentMessage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.SubagentPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExecutionActivityMapperTest {

    @Test
    fun assistantKeepsTheSearchQueryWhenNoMatchesWereReported() {
        val tool = ToolCall("s", "Search", ToolCallStatus.COMPLETED, kind = ToolCallKind.SEARCH,
            searchPattern = "dropdown guidelines")
        val event = tool.activity(null, "C:/project", AssistantPhase)
        assertTrue("dropdown guidelines" in event.detail)
        assertTrue("dropdown guidelines" in tool.copy(searchPattern = null).activity(event, "", AssistantPhase).detail)
    }

    @Test
    fun assistantShowsCommandBehindEncodingAndOnlyMasksSensitiveArguments() {
        val prefix = "[Console]::OutputEncoding = [System.Text.Encoding]::UTF8; " +
            "\$OutputEncoding = [Console]::OutputEncoding; "
        fun command(text: String) = ToolCall("cmd", prefix + text, ToolCallStatus.COMPLETED,
            kind = ToolCallKind.EXECUTE).activity(null, "C:/project", AssistantPhase).detail
        val script = "\$env:JAVA_HOME='C:/jdk'; rg --files"
        assertEquals("$ $prefix$script", command(script))
        val safe = command("curl --header 'Authorization: Bearer privateValue'")
        assertEquals("$ ${prefix}curl --header 'Authorization: Bearer [скрыто]'", safe)
        val long = "rg \"token\" src " + "x".repeat(350) + "\npython -c 'print(42)'"
        assertEquals("$ $prefix" + long.replace("\n", "\n> "), command(long))
        assertEquals("$ ${prefix}curl --token '[скрыто]' --output data",
            command("curl --token 'private value' --output data"))
        assertEquals("$ $prefix\$env:MY_SECRET='[скрыто]'; git status",
            command("\$env:MY_SECRET='privateValue'; git status"))
    }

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
        val success = tool.copy(status = ToolCallStatus.COMPLETED, output = listOf())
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
        val running = tool.copy(command = script, status = ToolCallStatus.IN_PROGRESS, output = listOf())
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
            assertEquals(message, tool.activityOutput().text)
        }
    }

    @Test
    fun unfinishedCommandIsNotShownAsRunningAfterTheTurn() {
        val command = "./gradlew :desktopApp:compileKotlinJvm"
        val tool = ToolCall("gradle", command, ToolCallStatus.IN_PROGRESS, kind = ToolCallKind.EXECUTE)
        val window = MessageWindow(listOf(tool), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
        val state = SessionState(SessionStatus.Running, window)
        for ((outcome, title) in mapOf(
            "done" to "Итог не получен",
            "failed" to "Ошибка сеанса · итог не получен",
            "cancelled" to "Отменено · итог не получен",
        )) {
            val rows = mutableListOf<Activity>()
            val mapper = ExecutionActivityMapper("run", "Исполнение", "/project", { false }, rows::add)
            mapper.observe(state, listOf())
            mapper.finish(state.copy(status = SessionStatus.Idle), outcome)
            val latest = rows.last()
            assertEquals(rows.first().id, latest.id)
            assertEquals(title, latest.title)
            assertEquals(if (outcome == "done") "" else outcome, latest.status)
            assertEquals("$ $command", latest.detail)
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
    fun dialogueShowsBareThinkingMarkerUntilItFinishes() {
        val rows = mutableListOf<Activity>()
        val mapper = ExecutionActivityMapper("run", AssistantPhase, "/project", { false }, rows::add)
        val marker = ToolCall("a", "thinking", ToolCallStatus.IN_PROGRESS)
        val window = MessageWindow(listOf(marker), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
        val state = SessionState(SessionStatus.Running, window, turn = SessionTurn("id", SessionTurn.Status.Running))
        mapper.observe(state, listOf())
        assertEquals("Размышляет", rows.single().title)
        mapper.finish(state, "done")
        assertEquals("done", rows.last().status)
        assertEquals(rows.first().id, rows.last().id)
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
    fun criteriaStreamShowsTheAnswerAfterThinkingWithoutWaitingForCompleteJson() {
        val rows = mutableListOf<Activity>()
        val mapper = ExecutionActivityMapper("run", "Критерии", "/project", { false }, rows::add)
        val window = MessageWindow(listOf(), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
        val state = SessionState(SessionStatus.Running, window, turn = SessionTurn("id", SessionTurn.Status.Running))
        val reason = AgentMessage("reason", listOf(SessionContent.Text("Thinking...")), reasoning = true)
        val complete = """{"criteria":[{"title":"Проверка","levels":["Нет","Частично","Да"]}]}"""
        val prefix = complete.substringBefore(",")
        fun reply(text: String) = state.copy(
            messages = window.copy(items = listOf(reason, AgentMessage("answer", listOf(SessionContent.Text(text))))),
        )

        mapper.observe(state.copy(messages = window.copy(items = listOf(reason))), listOf())
        assertEquals("Thinking...", rows.last().title)
        mapper.observe(reply(prefix), listOf())
        assertEquals(prefix, rows.last().title)
        assertEquals("running", rows.last().status)
        val id = rows.last().id
        mapper.observe(reply(complete), listOf())
        assertEquals(id, rows.last().id)
        assertEquals(complete, rows.last().title)
        mapper.finish(reply(complete), "done")
        assertEquals("done", rows.last().status)
        assertEquals("[скрыто]", """{"criteria":["sk-12345678901234567890"]}""".activityMessage("Критерии", false))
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

    @Test
    fun dialogReasoningShowsOnlyTheLatestThoughtLine() {
        for (phase in listOf(AssistantPhase, SubagentPhase)) {
            val rows = mutableListOf<Activity>()
            val mapper = ExecutionActivityMapper("run", phase, "/project", { false }, rows::add)
            val window = MessageWindow(listOf(), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
            val state = SessionState(
                SessionStatus.Running, window, turn = SessionTurn("id", SessionTurn.Status.Running),
            )
            fun think(vararg lines: String) = state.copy(
                messages = window.copy(
                    items = listOf(
                        AgentMessage("reason", listOf(SessionContent.Text(lines.joinToString("\n"))), reasoning = true),
                    ),
                ),
            )

            mapper.observe(think("Сверяю отчёты оценщика", ""), listOf())
            assertEquals("reasoning", rows.single().kind)
            assertEquals("Сверяю отчёты оценщика", rows.single().title)
            assertEquals("running", rows.single().status)
            val id = rows.single().id
            mapper.observe(
                think("Сверяю отчёты оценщика", "Вторая гипотеза слабее", " ", "Третья не завершена"), listOf(),
            )
            assertEquals("Третья не завершена", rows.last().title)
            assertEquals(id, rows.last().id)
            val long = "Подробная мысль ".repeat(40)
            mapper.observe(think("Короткая", long), listOf())
            assertEquals("…" + long.takeLast(240).trim(), rows.last().title)
            mapper.finish(think("Подвожу итог"), "done")
            assertEquals("Подвожу итог", rows.last().title)
            assertEquals("done", rows.last().status)
            assertEquals("[скрыто]", """{"criteria":["sk-12345678901234567890"]}""".activityMessage(phase, true))
        }
    }
}
