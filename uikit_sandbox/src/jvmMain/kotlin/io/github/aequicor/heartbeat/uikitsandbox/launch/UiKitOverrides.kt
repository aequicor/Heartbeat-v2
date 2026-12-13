package io.github.aequicor.heartbeat.uikitsandbox.launch

/**
 * Raw override values from the environment or a Gradle property. They stay raw on purpose:
 * [UiKitLaunchResolver] validates them and reports an explicit error instead of falling back to a
 * "first available" route.
 */
data class UiKitOverrides(
    val section: String? = null,
    val id: String? = null,
    val state: String? = null,
    val appearance: String? = null,
    val density: String? = null,
    val width: String? = null,
    val rtl: String? = null,
    val reducedMotion: String? = null,
) {
    val isEmpty: Boolean
        get() = section == null &&
            id == null &&
            state == null &&
            appearance == null &&
            density == null &&
            width == null &&
            rtl == null &&
            reducedMotion == null

    companion object {
        const val PropertyPrefix: String = "hb.uikit."
        const val EnvironmentPrefix: String = "HB_UIKIT_"

        /** Property names of every overridable field, in the order the debug panel shows them. */
        val fields: List<String> = listOf(
            "section",
            "id",
            "state",
            "appearance",
            "density",
            "width",
            "rtl",
            "reduced-motion",
        )

        fun fieldKey(field: String): String = field

        fun environmentName(field: String): String =
            EnvironmentPrefix + field.uppercase().replace('-', '_')

        fun propertyName(field: String): String = PropertyPrefix + field

        fun from(lookup: (String) -> String?): UiKitOverrides = UiKitOverrides(
            section = lookup("section"),
            id = lookup("id"),
            state = lookup("state"),
            appearance = lookup("appearance"),
            density = lookup("density"),
            width = lookup("width"),
            rtl = lookup("rtl"),
            reducedMotion = lookup("reduced-motion") ?: lookup("reducedMotion"),
        )
    }
}

/** Where an effective field came from; the debug panel never hides an automation override. */
enum class UiKitOverrideSource {
    Code,
    Environment,
    GradleProperty,
}

data class UiKitEffectiveLaunch(
    val launch: UiKitLaunch,
    val sources: Map<String, UiKitOverrideSource>,
) {
    fun sourceOf(field: String): UiKitOverrideSource =
        sources[field] ?: UiKitOverrideSource.Code
}
