package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

private val SensitiveContent = Regex(
    "(?i)(sk-[A-Za-z0-9_-]{20,}|gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|" +
        "AKIA[A-Z0-9]{16}|xox[baprs]-[A-Za-z0-9-]{20,}|-----BEGIN [A-Z ]*PRIVATE KEY-----|" +
        "(?:api[_-]?key|access[_-]?token|password|secret)\\s*[:=]\\s*[\"']?[A-Za-z0-9_./+=-]{12,})",
)

internal fun containsSecrets(text: String): Boolean = SensitiveContent.containsMatchIn(text)

internal fun String.redactSecrets(): String = replace(SensitiveContent, "[скрыто]")
