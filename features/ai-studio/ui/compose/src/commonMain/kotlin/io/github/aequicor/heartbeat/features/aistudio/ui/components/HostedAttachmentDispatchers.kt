package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow

@Inject
internal class HostedAttachmentDispatchers(
    @Named("io") val io: CoroutineDispatcher,
    @Named("studio-default") val default: CoroutineDispatcher,
)

private class HostedAttachmentEnvironment(
    val dispatchers: HostedAttachmentDispatchers,
    val screen: StateFlow<AiStudioScreenState>?,
)

private val LocalHostedAttachmentDispatchers = staticCompositionLocalOf<HostedAttachmentEnvironment?> { null }

@Composable
internal fun ProvideHostedAttachmentDispatchers(
    dispatchers: HostedAttachmentDispatchers,
    screen: StateFlow<AiStudioScreenState>? = null,
    content: @Composable () -> Unit,
) {
    val environment = remember(dispatchers, screen) { HostedAttachmentEnvironment(dispatchers, screen) }
    CompositionLocalProvider(LocalHostedAttachmentDispatchers provides environment, content = content)
}

@Composable
@ReadOnlyComposable
internal fun hostedAttachmentDispatchers(): HostedAttachmentDispatchers? =
    LocalHostedAttachmentDispatchers.current?.dispatchers

@Composable
@ReadOnlyComposable
internal fun hostedAttachmentScreen(): StateFlow<AiStudioScreenState>? =
    LocalHostedAttachmentDispatchers.current?.screen
