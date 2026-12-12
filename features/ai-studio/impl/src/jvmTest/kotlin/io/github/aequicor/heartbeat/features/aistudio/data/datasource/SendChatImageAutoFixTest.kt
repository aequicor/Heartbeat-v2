package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.features.aiengine.api.session.QuestionnaireAnswer
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatConversationDaoImpl
import io.github.aequicor.heartbeat.features.aistudio.data.dao.UntrackedChatDraftOwnership
import io.github.aequicor.heartbeat.features.aistudio.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatAttachmentDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatHistoryDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentTransferMode
import io.github.aequicor.heartbeat.features.aistudio.domain.model.BackgroundChatTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatEngineOptions
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatEngineTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ImageSessionRestoredNotice
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SentMessageAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.PrepareChatContextUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.RestartEngineSessionUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SendChatMessageUseCaseImpl
import java.lang.reflect.Proxy
import java.util.Collections
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertNull

class SendChatImageAutoFixTest {

    private val pngBytes = byteArrayOf(
        0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(),
        0x0d, 0x0a, 0x1a.toByte(), 0x0a, 'x'.code.toByte(), 'y'.code.toByte(),
    )

    @Test
    fun restartsEngineSessionAndResendsOnceWhenImagesAreDropped() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            val dao = chatDao(driver)
            val first = FakeConversation(dropsImages = true)
            val second = FakeConversation(dropsImages = false)
            val restarts = Collections.synchronizedList(mutableListOf<ChatEngineConversationDataSource>())
            val useCase = useCase(dao, first, second, restarts)
            val turns = mutableListOf<ChatTurn>()
            useCase("session", "message", "look at the image", listOf(pngAttachment()), "input-1", null,
                started = { true }, update = { turns += it }).getOrThrow()

            assertEquals(1, restarts.size)
            assertSame(first, restarts.single())
            assertEquals(1, first.sends)
            assertEquals(1, second.sends)
            val final = turns.last()
            assertEquals("seen", final.reply?.text)
            assertEquals(ImageSessionRestoredNotice, final.reply?.notice)
            assertEquals(ChatHistoryEntry.Delivery.Sent, final.user.delivery)
        }
    }

    @Test
    fun secondDropRejectionFallsBackToUnsupportedImagesError() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            val dao = chatDao(driver)
            val first = FakeConversation(dropsImages = true)
            val second = FakeConversation(dropsImages = true)
            val restarts = Collections.synchronizedList(mutableListOf<ChatEngineConversationDataSource>())
            val useCase = useCase(dao, first, second, restarts)
            val turns = mutableListOf<ChatTurn>()
            useCase("session", "message", "look at the image", listOf(pngAttachment()), "input-1", null,
                started = { true }, update = { turns += it }).getOrThrow()

            assertEquals(1, restarts.size)
            assertEquals(1, second.sends)
            val final = turns.last()
            assertNull(final.reply)
            assertEquals("Выбранная модель или подключение не поддерживает изображения", final.user.error)
            assertEquals(ChatHistoryEntry.Delivery.Failed, final.user.delivery)
        }
    }

    @Test
    fun plainTurnWithoutImagesNeverRestarts() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            val dao = chatDao(driver, withImage = false)
            val first = FakeConversation(dropsImages = true)
            val second = FakeConversation(dropsImages = false)
            val restarts = Collections.synchronizedList(mutableListOf<ChatEngineConversationDataSource>())
            val useCase = useCase(dao, first, second, restarts)
            val turns = mutableListOf<ChatTurn>()
            useCase("session", "message", "look at the image", emptyList(), "input-1", null,
                started = { true }, update = { turns += it }).getOrThrow()

            assertEquals(1, first.sends)
            assertEquals(0, second.sends)
            assertEquals(0, restarts.size)
            assertNull(turns.last().reply?.notice)
            assertEquals("Выбранная модель или подключение не поддерживает изображения", turns.last().user.error)
        }
    }

    private fun useCase(
        dao: ChatConversationDaoImpl,
        first: FakeConversation,
        second: FakeConversation,
        restarts: MutableList<ChatEngineConversationDataSource>,
    ): SendChatMessageUseCaseImpl {
        val files = testProxy<ChatAttachmentDataSource> { method, _ ->
            when (method) {
                "reference" -> "file:///file.png"
                "read" -> "file:///file.png" to pngBytes
                else -> error("Unexpected attachment call: $method")
            }
        }
        return SendChatMessageUseCaseImpl(
            ChatConversationDataSourceImpl(dao),
            PrepareChatContextUseCase { Result.success(first) },
            RestartEngineSessionUseCase { _, stale ->
                restarts += stale
                Result.success(second)
            },
            files,
            testProxy<ChatHistoryDataSource> { method, _ -> error("Unexpected history call: $method") },
        )
    }

    private fun TestScope.chatDao(driver: JdbcSqliteDriver, withImage: Boolean = true): ChatConversationDaoImpl {
        HeartbeatDatabase.Schema.create(driver)
        val db = HeartbeatDatabase(driver)
        db.studioSessionQueries.insertSession("session", "00000000-0000-0000-0000-000000000000", "Chat", 0, 0, null)
        db.chatQueries.insertAttachment("draft-file", "file.png", "image/png", 10, "file:///file.png", null, "{}")
        db.chatDraftQueries.insertDraft("session", "input-1", "look at the image")
        if (withImage) db.chatDraftQueries.insertDraftFile("session", 0, "file", "draft-file", "resource")
        return ChatConversationDaoImpl(
            object : DatabaseConnection { override val driver = driver },
            StandardTestDispatcher(testScheduler), Mutex(), UntrackedChatDraftOwnership,
        )
    }

    private fun pngAttachment() = ChatAttachment(
        id = "file", name = "file.png", kind = "Image", content = "", date = null, storageId = null, size = 10,
        source = AttachmentFile("file", "file.png", AttachmentLocation.Original("file:///file.png"), null, "image/png", 10),
        mimeType = "image/png",
    )

    private inline fun <reified T> testProxy(crossinline call: (String, Array<out Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            call(method.name, args ?: emptyArray())
        } as T

    private class FakeConversation(private val dropsImages: Boolean) : ChatEngineConversationDataSource {

        var sends = 0
        var closed = false

        override val settings = ChatEngineOptions(model = null, reasoning = null)

        override suspend fun setAgentSetting(key: AcpSettingKey, value: SessionSettings.Value) = Unit

        override suspend fun resolveAttachmentUri(file: AttachmentFile, transferMode: AttachmentTransferMode): String =
            (file.location as? AttachmentLocation.Original)?.reference ?: "file:///file.png"

        override suspend fun select(id: String, value: String): ChatEngineOptions = settings

        override suspend fun send(
            text: String,
            snapshots: List<SentMessageAttachment>,
            beforeDispatch: suspend () -> Unit,
            update: suspend (ChatEngineTurn) -> Unit,
        ) {
            sends++
            beforeDispatch()
            update(ChatEngineTurn(status = ChatEngineTurn.Status.Running))
            if (dropsImages) {
                update(
                    ChatEngineTurn(
                        text = "degraded answer",
                        status = ChatEngineTurn.Status.Rejected,
                        rejection = ChatEngineTurn.Rejection.ImageDroppedInSession,
                    ),
                )
            } else {
                update(ChatEngineTurn(text = "seen", status = ChatEngineTurn.Status.Completed))
            }
        }

        override suspend fun observeBackground(update: suspend (BackgroundChatTurn) -> Unit) = Unit

        override suspend fun cancel() = Unit

        override suspend fun close() {
            closed = true
        }

        override fun answerPermission(requestId: String, optionId: String) = Unit

        override fun cancelPermission(requestId: String) = Unit

        override fun answerQuestionnaire(requestId: String, answer: QuestionnaireAnswer) = Unit
    }
}
