# Пример фичи аккаунта. Домен, Store и DI

## `feature/impl/domain/datasource/AccountDataSource.kt`

```kotlin
import kotlin.Throws as Throwable

internal interface AccountDataSource {

    @Throwable(AccountRefreshException::class, CancellationException::class)
    suspend fun refreshName(accountId: String): String
}
```

## `feature/impl/domain/datasource/ChatDataSource.kt`

```kotlin
internal interface ChatDataSource {

    fun send(text: String)

    fun cancel()
}
```

## `feature/impl/domain/util/Result.kt`

```kotlin
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Throwable(CancellationException::class)
internal fun <T> Result<T>.rethrowCancellation(): Result<T> {
    val failure = exceptionOrNull()
    if (failure is CancellationException) throw failure
    return this
}
```

## `feature/impl/domain/interactor/ProjectsSessionsInteractor.kt`

```kotlin
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface ProjectsSessionsInteractor {

    @Throwable(CancellationException::class)
    suspend fun search(query: String): Result<List<ProjectTree>>
}
```

## `feature/impl/domain/usecase/RefreshAccountNameUseCase.kt`

```kotlin
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal fun interface RefreshAccountNameUseCase {

    @Throwable(CancellationException::class)
    suspend operator fun invoke(accountId: String): Result<String>
}
```

## `feature/impl/domain/usecase/RefreshAccountNameUseCaseImpl.kt`

```kotlin
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class RefreshAccountNameUseCaseImpl(private val accounts: AccountDataSource) : RefreshAccountNameUseCase {

    @Throwable(CancellationException::class)
    override suspend fun invoke(accountId: String): Result<String> =
        runCatching { accounts.refreshName(accountId) }.rethrowCancellation()
}
```

| Ситуация при обновлении аккаунта | Как обработать |
| --- | --- |
| Источник временно недоступен | При первой загрузке покажи `Error` с кнопкой «Повторить». Если профиль уже виден, оставь его в `Loaded` и покажи внутри него `RefreshBanner` с сообщением и той же кнопкой. |
| Аккаунт не найден | Покажи полноэкранный `Error` с текстом «Аккаунт не найден» без кнопки повтора. |
| Операция отменена | Передай `CancellationException` вызывающей корутине. Отмена завершает работу без сообщения об ошибке и повторного запроса. |

## `feature/impl/presentation/account/AccountScreenState.kt`

```kotlin
public sealed interface AccountScreenState {

    public data object Loading : AccountScreenState

    public data class Loaded(
        val displayName: String,
        val refreshButton: Button = Button(label = "Обновить", action = Button.AccountAction.Refresh),
        val refreshBanner: RefreshBanner? = null,
    ) : AccountScreenState {

        public data class Button(val label: String, val action: AccountAction) {

            public enum class AccountAction {

                Refresh,
            }
        }

        public data class RefreshBanner(val message: String)
    }

    public data class Error(val message: String, val showRetry: Boolean = false) : AccountScreenState
}
```

## `feature/impl/presentation/account/AccountScreenAction.kt`

```kotlin
public sealed interface AccountScreenAction {

    public data object Load : AccountScreenAction

    public data class ButtonClicked(
        val buttonAction: AccountScreenState.Loaded.Button.AccountAction,
    ) : AccountScreenAction

    public data class ThemeChanged(val isDark: Boolean) : AccountScreenAction

    public data class OpenChat(val account: Account) : AccountScreenAction
}
```

## `feature/impl/presentation/account/AccountStore.kt`

```kotlin
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public interface AccountStore {

    public val state: StateFlow<AccountScreenState>

    @Throwable(CancellationException::class)
    public suspend fun dispatch(action: AccountScreenAction)
}
```

## `feature/impl/presentation/account/AccountStoreFactory.kt`

```kotlin
import kotlinx.coroutines.CoroutineScope

public fun interface AccountStoreFactory {

    public fun create(accountId: String, scope: CoroutineScope): AccountStore
}
```

## `feature/impl/presentation/account/AccountStoreImpl.kt`

```kotlin
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class AccountStoreImpl(
    private val accountId: String,
    private val refreshAccountName: RefreshAccountNameUseCase,
    private val scope: CoroutineScope,
    private val defaultDispatcher: CoroutineDispatcher,
) : AccountStore {

    private val refreshMutex = Mutex()
    private val mutableState = MutableStateFlow<AccountScreenState>(AccountScreenState.Loading)

    override val state: StateFlow<AccountScreenState> = mutableState.asStateFlow()

    @Throwable(CancellationException::class)
    override suspend fun dispatch(action: AccountScreenAction) {
        currentCoroutineContext().ensureActive()
        val operation = scope.async { handle(action) }
        try {
            operation.await()
        } catch (cancelled: CancellationException) {
            operation.cancel(cancelled)
            throw cancelled
        }
    }

    @Throwable(CancellationException::class)
    private suspend fun handle(action: AccountScreenAction) {
        when (action) {
            AccountScreenAction.Load -> refresh()
            is AccountScreenAction.ButtonClicked -> when (action.buttonAction) {
                AccountScreenState.Loaded.Button.AccountAction.Refresh -> refresh()
            }
            is AccountScreenAction.ThemeChanged -> TODO("Применить выбранную тему")
            is AccountScreenAction.OpenChat -> TODO("Проверить доступность и запросить переход в чат аккаунта")
        }
    }

    @Throwable(CancellationException::class)
    private suspend fun refresh(): Unit = refreshMutex.withLock {
        val result = withContext(defaultDispatcher) { refreshAccountName(accountId) }
        mutableState.value = result.fold(
            onSuccess = { name -> AccountScreenState.Loaded(displayName = name) },
            onFailure = { error -> stateAfterFailure(mutableState.value, error) },
        )
    }

    private fun stateAfterFailure(current: AccountScreenState, error: kotlin.Throwable): AccountScreenState =
        TODO("Выбрать Error или баннер в Loaded по причине сбоя и текущему состоянию")
}
```

## `feature/impl/di/AccountBindings.kt`

```kotlin
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import io.github.aequicor.heartbeat.di.AppScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch

@BindingContainer
@ContributesTo(AppScope::class)
public interface AccountBindings {

    public companion object {

        @Provides
        internal fun provideAccountServiceApi(impl: AccountServiceApiImpl): AccountServiceApi = impl

        @Provides
        internal fun provideAccountDao(impl: AccountDaoImpl): AccountDao = impl

        @Provides
        internal fun provideAccountDataSource(impl: AccountDataSourceImpl): AccountDataSource = impl

        @Provides
        internal fun provideRefreshAccountNameUseCase(impl: RefreshAccountNameUseCaseImpl): RefreshAccountNameUseCase =
            impl

        @Provides
        internal fun provideAccountStoreFactory(
            refreshAccountName: RefreshAccountNameUseCase,
            @Named("default") defaultDispatcher: CoroutineDispatcher,
        ): AccountStoreFactory =
            AccountStoreFactory { accountId, scope ->
                val store = AccountStoreImpl(accountId, refreshAccountName, scope, defaultDispatcher)
                scope.launch { store.dispatch(AccountScreenAction.Load) }
                store
            }
    }
}
```
