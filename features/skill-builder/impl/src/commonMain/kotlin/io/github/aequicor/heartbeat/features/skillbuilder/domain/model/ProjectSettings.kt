package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/** Project-local snapshot options. Public entries are portable; private entries stay on this machine. */
public data class ProjectSettings(
    val exclusions: List<SnapshotExclusion> = listOf(),
) {

    public data class SnapshotExclusion(
        val path: String,
        val scope: SnapshotScope,
    )

    public enum class SnapshotScope { Public, Private }
}
