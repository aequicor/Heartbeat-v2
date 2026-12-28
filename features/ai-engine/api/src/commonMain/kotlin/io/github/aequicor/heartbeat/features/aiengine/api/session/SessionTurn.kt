package io.github.aequicor.heartbeat.features.aiengine.api.session

public data class SessionTurn(
    val id: String,
    val status: Status,
    val accepted: Boolean = false,
    val failure: Failure? = null,
    val stopReason: StopReason? = null,
) {

    public enum class Status {
        Running, Completed, Stopped,

        /** The engine confirmed the prompt was not admitted. */
        Rejected,

        /** Delivery could not be confirmed. */
        SendFailed,

        /** The engine accepted the prompt and failed while producing the reply. */
        Failed,
    }

    /** Reported by the engine when a turn stops before normal completion. */
    public enum class StopReason {
        MaxTokens, MaxTurnRequests, Refusal, Cancelled,
    }

    public enum class Failure {
        RateLimited,
        ImageUnsupported,
        EmbeddedResourceUnsupported,

        /** The completed reply reports that attached images were replaced with placeholders. */
        ImageDroppedInSession,
    }
}
