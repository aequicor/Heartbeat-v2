package io.github.aequicor.heartbeat.navigation.compose

/** A file already resolved by its owning feature. Raw Markdown URIs never grant local access. */
public data class ExternalFile(
    val location: String,
    val name: String,
    val mimeType: String? = null,
    val revealOnly: Boolean = false,
)
