# Пример фичи аккаунта. API и слой данных

## `feature/api/model/Account.kt`

```kotlin
public data class Account(
    public val id: String,
    public val displayName: String,
)
```

## `feature/api/navigation/Router.kt`

```kotlin
public interface Router {

    public fun openAccountChat(account: Account)
}
```

## `feature/api/checker/AccountChatAvailabilityChecker.kt`

```kotlin
public fun interface AccountChatAvailabilityChecker {

    public fun isAvailable(): Boolean
}
```

## `feature/api/exception/AccountRefreshException.kt`

```kotlin
public sealed class AccountRefreshException(cause: Throwable?) : Exception(cause) {

    public class Unavailable(cause: Throwable) : AccountRefreshException(cause)

    public class NotFound(cause: Throwable? = null) : AccountRefreshException(cause)
}
```

## `feature/impl/data/api/AccountServiceApi.kt`

```kotlin
import kotlin.Throws as Throwable

internal interface AccountServiceApi {

    @Throwable(AccountServiceException::class, CancellationException::class)
    suspend fun getAccount(request: RequestAccountDto): AccountDto

    @Throwable(AccountServiceException::class, CancellationException::class)
    suspend fun createAccount(request: CreateAccountRequestDto): AccountDto
}
```

## `feature/impl/data/api/AccountServiceApiImpl.kt`

```kotlin
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class AccountServiceApiImpl(
    private val client: HttpClient,
    @Named("io") private val ioDispatcher: CoroutineDispatcher,
) : AccountServiceApi {

    @Throwable(AccountServiceException::class, CancellationException::class)
    override suspend fun getAccount(request: RequestAccountDto): AccountDto = withContext(ioDispatcher) {
        accountRequest {
            client.get {
                url { appendPathSegments("accounts", request.accountId, encodeSlash = true) }
            }.body<AccountDto>()
        }
    }

    @Throwable(AccountServiceException::class, CancellationException::class)
    override suspend fun createAccount(request: CreateAccountRequestDto): AccountDto = withContext(ioDispatcher) {
        accountRequest {
            client.post("accounts") {
                contentType(ContentType.Application.Json)
                setBody(request)
            }.body<AccountDto>()
        }
    }

    @Throwable(AccountServiceException::class, CancellationException::class)
    private suspend fun <T> accountRequest(call: suspend () -> T): T =
        TODO("Выполнить запрос, преобразовать сбой в AccountServiceException и передать отмену вызывающей корутине")
}
```

Для этого примера платформа предоставляет графу Metro клиент Ktor с базовым URL бэкенда, JSON-сериализацией и `expectSuccess = true`. Через параметр конструктора `AccountServiceApiImpl` получает готовый клиент. [GET и POST в Ktor](https://ktor.io/docs/client-requests.html)

## `feature/impl/data/dto/RequestAccountDto.kt`

```kotlin
import kotlinx.serialization.Serializable

@Serializable
internal data class RequestAccountDto(val accountId: String) {

    companion object {

        fun toDto(accountId: String): RequestAccountDto =
            TODO("Сформировать запрос на получение аккаунта по идентификатору")
    }
}

internal fun RequestAccountDto.toDomain(): String =
    TODO("Извлечь идентификатор аккаунта из запроса на получение")
```

## `feature/impl/data/dto/CreateAccountRequestDto.kt`

```kotlin
import kotlinx.serialization.Serializable

@Serializable
internal data class CreateAccountRequestDto(val displayName: String) {

    companion object {

        fun toDto(displayName: String): CreateAccountRequestDto =
            TODO("Сформировать запрос на создание аккаунта по отображаемому имени")
    }
}

internal fun CreateAccountRequestDto.toDomain(): String =
    TODO("Извлечь отображаемое имя из запроса на создание аккаунта")
```

## `feature/impl/data/dto/AccountDto.kt`

```kotlin
import kotlinx.serialization.Serializable

@Serializable
internal data class AccountDto(val id: String, val displayName: String)

internal fun AccountDto.toDomain(): Account =
    TODO("Преобразовать ответ бэкенда в доменную модель аккаунта")

internal fun Account.toDto(): AccountDto =
    TODO("Преобразовать доменную модель аккаунта в DTO бэкенда")
```

## `feature/impl/data/dao/AccountDao.kt`

```kotlin
import kotlin.Throws as Throwable

internal interface AccountDao {

    @Throwable(DaoException::class, CancellationException::class)
    suspend fun insert(account: AccountEntity)

    @Throwable(DaoException::class, CancellationException::class)
    suspend fun findById(id: String): AccountEntity?

    @Throwable(DaoException::class, CancellationException::class)
    suspend fun update(account: AccountEntity)

    @Throwable(DaoException::class, CancellationException::class)
    suspend fun delete(id: String)

    @Throwable(DaoException::class, CancellationException::class)
    suspend fun upsert(account: AccountEntity)
}
```

## `feature/impl/data/dao/AccountDaoImpl.kt`

```kotlin
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class AccountDaoImpl(
    private val connection: DatabaseConnection,
    @Named("io") private val ioDispatcher: CoroutineDispatcher,
) : AccountDao {

    @Throwable(DaoException::class, CancellationException::class)
    override suspend fun insert(account: AccountEntity): Unit = withContext(ioDispatcher) {
        withQueries { insertAccount(account.id, account.displayName) }
    }

    @Throwable(DaoException::class, CancellationException::class)
    override suspend fun findById(id: String): AccountEntity? = withContext(ioDispatcher) {
        withQueries { selectAccountById(id, ::AccountEntity).executeAsOneOrNull() }
    }

    @Throwable(DaoException::class, CancellationException::class)
    override suspend fun update(account: AccountEntity): Unit = withContext(ioDispatcher) {
        withQueries { updateAccount(displayName = account.displayName, id = account.id) }
    }

    @Throwable(DaoException::class, CancellationException::class)
    override suspend fun delete(id: String): Unit = withContext(ioDispatcher) {
        withQueries { deleteAccount(id) }
    }

    @Throwable(DaoException::class, CancellationException::class)
    override suspend fun upsert(account: AccountEntity): Unit = withContext(ioDispatcher) {
        withQueries { upsertAccount(account.id, account.displayName) }
    }

    @Throwable(DaoException::class, CancellationException::class)
    private suspend fun <T> withQueries(operation: AccountQueries.() -> T): T =
        TODO("Выполнить операцию с AccountQueries(connection.driver), преобразовать ошибку БД и передать отмену")
}
```

DAO получает из графа `DatabaseConnection`. В сэмпле `AccountQueries` обозначает класс, который SQLDelight генерирует из файла `Account.sq`.

## `feature/impl/data/entity/AccountEntity.kt`

```kotlin
import kotlinx.serialization.Serializable

@Serializable
internal data class AccountEntity(val id: String, val displayName: String)

internal fun AccountEntity.toDomain(): Account =
    TODO("Преобразовать запись БД в доменную модель аккаунта")

internal fun Account.toEntity(): AccountEntity =
    TODO("Преобразовать доменную модель аккаунта в запись БД")
```

## `feature/impl/data/datasource/AccountDataSourceImpl.kt`

```kotlin
import kotlin.Throws as Throwable

@Inject
internal class AccountDataSourceImpl(
    private val api: AccountServiceApi,
    private val dao: AccountDao,
) : AccountDataSource {

    @Throwable(AccountRefreshException::class, CancellationException::class)
    override suspend fun refreshName(accountId: String): String =
        TODO("Получить актуальное имя аккаунта у бэкенда, сохранить в БД и вернуть в домен")
}
```

## `feature/impl/data/datasource/ChatDataSourceImpl.kt`

```kotlin
@Inject
internal class ChatDataSourceImpl(private val session: Session) : ChatDataSource {

    override fun send(text: String): Unit = TODO("Передать сообщение в сессию агента")

    override fun cancel(): Unit = TODO("Отменить текущий запрос в сессии агента")
}
```
