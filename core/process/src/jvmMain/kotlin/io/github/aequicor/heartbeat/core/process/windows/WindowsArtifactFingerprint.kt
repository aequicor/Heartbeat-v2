package io.github.aequicor.heartbeat.core.process.windows

internal data class WindowsArtifactFingerprint(
    val sha256: String,
    val signature: WindowsArtifactSignature,
)
