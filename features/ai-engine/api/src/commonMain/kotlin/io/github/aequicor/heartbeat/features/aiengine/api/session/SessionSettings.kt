package io.github.aequicor.heartbeat.features.aiengine.api.session

/** The settings currently exposed by a session. */
public data class SessionSettings(
    val model: Selector? = null,
    val reasoning: Selector? = null,
    val securityMode: Selector? = null,
    /** Supported configuration options in the order supplied by the agent. */
    val options: List<Option> = emptyList(),
) {

    public data class Option(
        val id: String,
        val name: String,
        val description: String?,
        val category: String?,
        val current: Value,
        val choices: List<Choice> = emptyList(),
        val currentConfirmed: Boolean = true,
    )

    public sealed interface Value {

        public data class ChoiceId(val id: String) : Value

        public data class Toggle(val enabled: Boolean) : Value
    }

    public data class Selector(
        val id: String,
        val current: String,
        val choices: List<Choice>,
        val currentConfirmed: Boolean = true,
    )

    public data class Choice(
        val id: String,
        val name: String,
        val description: String? = null,
        val group: String? = null,
        val groupName: String? = null,
    )
}
