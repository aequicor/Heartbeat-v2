package io.github.aequicor.heartbeat.features.skillbuilder.domain.util

private const val ProviderError =
    """не удалось подключиться к (?:провайдеру|поставщику) ИИ|""" +
        """(?:could not|failed to|unable to) connect to (?:the )?AI provider|""" +
        """connection error\.?\s*:\s*(?:connect |getaddrinfo )?(?:ECONNREFUSED|ECONNRESET|ETIMEDOUT|EAI_AGAIN|ENETUNREACH)\b"""

private val ProviderConnection = Regex(ProviderError, RegexOption.IGNORE_CASE)
private val ProviderTurnFailure = Regex(
    """^\s*(?:internal error:\s*)?turn failed:\s*(?:$ProviderError)""",
    RegexOption.IGNORE_CASE,
)
private val PermanentProviderError = Regex(
    """\b(?:401|403|unauthorized|forbidden)\b|invalid api key|authentication required|bad port|invalid url""",
    RegexOption.IGNORE_CASE,
)

internal fun String.isProviderConnectionError(): Boolean = ProviderConnection.containsMatchIn(this)

internal fun String.isRetryableProviderError(): Boolean =
    isProviderConnectionError() && !PermanentProviderError.containsMatchIn(this)

internal fun String.isProviderTurnFailure(): Boolean =
    ProviderTurnFailure.containsMatchIn(this) && !PermanentProviderError.containsMatchIn(this)
