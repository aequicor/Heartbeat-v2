package io.github.aequicor.heartbeat.features.acp.api

import java.io.IOException

/** The message is suitable for the check log and excludes agent output, arguments and environment values. */
public class AcpProbeException(public val stage: Stage, message: String, cause: Throwable) :
    IOException(message, cause) {

    public constructor(started: Boolean, message: String, cause: Throwable) :
        this(if (started) Stage.Initialize else Stage.Launch, message, cause)

    public val started: Boolean get() = stage == Stage.Initialize || stage == Stage.NewSession

    public enum class Stage {

        Directory,
        Launch,
        Initialize,
        NewSession,
    }
}
