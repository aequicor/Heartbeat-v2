package io.github.aequicor.heartbeat.uikitsandbox.launch

/**
 * A typed initial parameter. A parameter is not a bag of strings: the catalog can render a toggle
 * as a toggle, a number as a number and a choice as a closed set, and the debug panel can show the
 * exact type that was resolved.
 */
sealed interface UiKitParamValue {

    /** Type name used by the registry and by the debug panel. */
    val type: String

    /** Value in the form the catalog shows to a human. */
    val display: String

    data class Text(val value: String) : UiKitParamValue {
        override val type: String = "text"
        override val display: String = "\"$value\""
    }

    data class Number(val value: Int) : UiKitParamValue {
        override val type: String = "number"
        override val display: String = value.toString()
    }

    data class Toggle(val value: Boolean) : UiKitParamValue {
        override val type: String = "toggle"
        override val display: String = value.toString()
    }

    data class Choice(val value: String) : UiKitParamValue {
        override val type: String = "choice"
        override val display: String = value
    }

    companion object {
        fun typeOf(value: UiKitParamValue): String = value.type
    }
}

/** Typed parameter declaration stored in the registry. */
data class UiKitParamSpec(
    val name: String,
    val value: UiKitParamValue,
)
