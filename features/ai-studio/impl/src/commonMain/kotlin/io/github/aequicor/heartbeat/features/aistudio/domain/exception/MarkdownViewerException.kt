package io.github.aequicor.heartbeat.features.aistudio.domain.exception

internal sealed class MarkdownViewerException(cause: Throwable? = null) : Exception(cause) {

    class Unavailable(cause: Throwable? = null) : MarkdownViewerException(cause)

    class InvalidCopyName : MarkdownViewerException()

    class CopyNameTaken : MarkdownViewerException()

    class Conflict : MarkdownViewerException()

    class WriteFailed(cause: Throwable) : MarkdownViewerException(cause)
}
