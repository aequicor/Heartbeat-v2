package io.github.aequicor.heartbeat.features.aiengine.api.session

private const val Mask = "[скрыто]"
private const val SecretName = """(?:password|passwd|pwd|secret|token|api[_-]?key|access[_-]?key|""" +
    """private[_-]?key|authorization|auth|cookie|credential|session[_-]?id|signature)"""
private const val Name = """(?:[\w-]*[_-])?$SecretName"""
private const val Value = """(?:"(?:[^"\\]++|\\.)*+(?:"|\z)|'(?:[^']++|'')*+(?:'|\z)|[^\s;&|"'{}),]+)"""
private val Assignment = Regex(
    """(?i)((?:(?<!\w)(?:-D|-P)?$Name["']?\s*[:=]\s*|""" +
        """(?<!\S)(?:--(?:$Name|auth|key|user)|-u)(?:\s+|=))(?:(?:Bearer|Basic)\s+)?)($Value)""",
)
private val PrivateKey = Regex("""(?s)-----BEGIN [A-Z ]*PRIVATE KEY-----.*?(?:-----END [A-Z ]*PRIVATE KEY-----|\z)""")
private val AuthUrl = Regex("""(?i)(\b[a-z][\w+.-]*://[^\s/@:]+:)[^\s/@]+(?=@)""")
private val CookieHeader = Regex("""(?i)(\bcookie:\s*)[^'"\r\n]+""")
private val Bearer = Regex("""(?i)(\bBearer\s+)[\w.+/=-]+""")
private val Credential = Regex(
    """\b(?:sk-|gh[pousr]_|github_pat_|xox[baprs]-|AKIA)[\w-]{16,}|""" +
        """\beyJ[\w-]+\.[\w-]+\.[\w-]+""",
)

/** The command goes into history. Mask values before building a title or splitting into lines. */
public fun String.maskCommandSecrets(): String {
    val text = replace(PrivateKey, Mask)
        .replace(AuthUrl) { it.groupValues[1] + Mask }
        .replace(CookieHeader) { it.groupValues[1] + Mask }
    return text.replace(Assignment) { match ->
        val (prefix, value) = match.destructured
        val quote = value.first().takeIf { it == '"' || it == '\'' }
        prefix + if (quote == null) Mask else "$quote$Mask$quote"
    }.replace(Bearer) { it.groupValues[1] + Mask }.replace(Credential, Mask)
}
