package io.github.aequicor.heartbeat.navigation.compose

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.coroutines.cancellation.CancellationException
import kotlin.Throws as Throwable

public fun interface ExternalFileOpener {

    /** Completes after an explicit choice or dismissal. Dismissal is not an OS error. */
    @Throwable(CancellationException::class)
    public suspend fun open(file: ExternalFile): Result<Unit>
}

// Fail closed when a detached renderer has no shell to confirm an external transfer.
@Suppress("CompositionLocalAllowlist", "NoNonPrivateGlobalVariables")
public val LocalExternalFileOpener: ProvidableCompositionLocal<ExternalFileOpener?> = staticCompositionLocalOf { null }
