package io.github.aequicor.heartbeat.features.mcp.di

import com.sun.jna.Platform
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.mcp.api.McpStorageStartup
import io.github.aequicor.heartbeat.features.mcp.data.configuration.DesktopMcpStorageStartupImpl
import io.github.aequicor.heartbeat.features.mcp.data.configuration.JvmMcpConfigurationLockImpl
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorageImpl
import io.github.aequicor.heartbeat.features.mcp.data.dao.McpConfigurationDaoImpl
import io.github.aequicor.heartbeat.features.mcp.data.secret.LinuxMcpSecretStoreImpl
import io.github.aequicor.heartbeat.features.mcp.data.secret.MacMcpSecretStoreImpl
import io.github.aequicor.heartbeat.features.mcp.data.secret.McpSecretStore
import io.github.aequicor.heartbeat.features.mcp.data.secret.UnavailableMcpSecretStoreImpl
import io.github.aequicor.heartbeat.features.mcp.data.secret.WindowsMcpSecretStoreImpl
import java.nio.file.Path
import kotlinx.coroutines.CoroutineDispatcher

@BindingContainer
@ContributesTo(AppScope::class)
public interface DefaultDesktopMcpStorageBindings {

    public companion object {

        @Provides
        @SingleIn(AppScope::class)
        internal fun provideMcpConfigurationStorage(
            connection: DatabaseConnection,
            dataDirectory: String,
            @Named("io") ioDispatcher: CoroutineDispatcher,
        ): McpConfigurationStorage = McpConfigurationStorageImpl(
            dao = McpConfigurationDaoImpl(connection, ioDispatcher),
            secretStore = desktopSecretStore(ioDispatcher),
            lock = JvmMcpConfigurationLockImpl(Path.of(dataDirectory), ioDispatcher),
        )

        @Provides
        internal fun provideDesktopMcpStorageStartup(storage: McpConfigurationStorage): McpStorageStartup =
            DesktopMcpStorageStartupImpl(storage)

        private fun desktopSecretStore(ioDispatcher: CoroutineDispatcher): McpSecretStore = when {
            Platform.isWindows() -> WindowsMcpSecretStoreImpl(ioDispatcher)
            Platform.isMac() -> MacMcpSecretStoreImpl(ioDispatcher)
            Platform.isLinux() -> LinuxMcpSecretStoreImpl(ioDispatcher)
            else -> UnavailableMcpSecretStoreImpl()
        }
    }
}
