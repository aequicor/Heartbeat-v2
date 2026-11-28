package io.github.aequicor.heartbeat.features.mcp.api

public sealed class McpConnectionSettingsException(message: String) : Exception(message) {

    public class InvalidSettings : McpConnectionSettingsException("Проверьте параметры MCP-подключения")

    public class Stale : McpConnectionSettingsException("Подключение изменилось. Откройте его заново")

    public class Unavailable : McpConnectionSettingsException("Не удалось проверить или сохранить MCP-подключение")
}
