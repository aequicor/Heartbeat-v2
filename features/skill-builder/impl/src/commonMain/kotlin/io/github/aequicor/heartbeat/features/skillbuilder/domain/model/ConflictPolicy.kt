package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/** What the wizard does when the tree contains changes it cannot attribute to the agent. */
public enum class ConflictPolicy {
    Stop,
    ContinueAndRestore,
    ContinueAndKeep,
}
