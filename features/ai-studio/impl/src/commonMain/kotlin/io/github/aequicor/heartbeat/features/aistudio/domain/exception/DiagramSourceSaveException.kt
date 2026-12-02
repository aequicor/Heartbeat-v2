package io.github.aequicor.heartbeat.features.aistudio.domain.exception

internal sealed class DiagramSourceSaveException(cause: Throwable? = null) : Exception(cause) {

    class Conflict : DiagramSourceSaveException()

    class Unavailable(cause: Throwable? = null) : DiagramSourceSaveException(cause)

    class WriteFailed(cause: Throwable) : DiagramSourceSaveException(cause)
}
