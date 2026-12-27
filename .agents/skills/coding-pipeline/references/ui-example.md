# Пример фичи аккаунта. Decompose и Compose

В этом примере Decompose использует `FeatureComponent`, чтобы передать готовый `AccountComponent` в UI. Экран аккаунта принимает сам `AccountComponent` и может использоваться отдельно.

## `feature/presentation/decompose/FeatureComponent.kt`

```kotlin
public interface FeatureComponent {

    public val account: AccountComponent
}
```

## `feature/presentation/decompose/FeatureComponentImpl.kt`

```kotlin
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.lifecycle.doOnDestroy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

internal class FeatureComponentImpl(
    componentContext: ComponentContext,
    accountId: String,
    dispatcher: CoroutineDispatcher,
    accountStoreFactory: AccountStoreFactory,
) : FeatureComponent {

    private val componentScope = CoroutineScope(SupervisorJob() + dispatcher)

    init {
        componentContext.lifecycle.doOnDestroy(componentScope::cancel)
    }

    override val account: AccountComponent =
        AccountComponentImpl(store = accountStoreFactory.create(accountId, componentScope))
}
```

## `feature/presentation/decompose/account/AccountComponent.kt`

```kotlin
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public interface AccountComponent {

    public val state: StateFlow<AccountScreenState>

    @Throwable(CancellationException::class)
    public suspend fun dispatch(action: AccountScreenAction)
}
```

## `feature/presentation/decompose/account/AccountComponentImpl.kt`

```kotlin
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class AccountComponentImpl(private val store: AccountStore) : AccountComponent {

    override val state: StateFlow<AccountScreenState> = store.state

    @Throwable(CancellationException::class)
    override suspend fun dispatch(action: AccountScreenAction) = store.dispatch(action)
}
```

## `feature/ui/compose/FeatureScreen.kt`

```kotlin
@Composable
internal fun FeatureScreen(component: FeatureComponent) {
    AccountScreen(component.account)
}
```

## `feature/ui/compose/AccountScreen.kt`

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun AccountScreen(component: AccountComponent) {
    val scope = rememberCoroutineScope()
    when (val state = component.state.collectAsState().value) {
        AccountScreenState.Loading -> Text("Загрузка…")
        is AccountScreenState.Loaded -> Column {
            Text(state.displayName)
            val button = state.refreshButton
            Button(onClick = {
                scope.launch { component.dispatch(AccountScreenAction.ButtonClicked(button.action)) }
            }) {
                Text(button.label)
            }
            state.refreshBanner?.let { TODO("Показать баннер обновления") }
        }
        is AccountScreenState.Error -> TODO("Показать ошибку с доступными действиями")
    }
}
```
