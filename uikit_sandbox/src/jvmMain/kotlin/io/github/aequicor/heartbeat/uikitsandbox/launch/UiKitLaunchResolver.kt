package io.github.aequicor.heartbeat.uikitsandbox.launch

import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbDensity

/** Result of merging the code default with automation overrides. */
sealed interface UiKitLaunchResult {

    data class Resolved(val effective: UiKitEffectiveLaunch) : UiKitLaunchResult

    /**
     * An override that cannot be applied. The app shows this as an explicit error; it never opens
     * another route silently.
     */
    data class Invalid(
        val field: String,
        val raw: String,
        val hint: String,
        val fallback: UiKitEffectiveLaunch,
    ) : UiKitLaunchResult
}

/**
 * Resolves the typed launch from the code default and the automation overrides.
 *
 * Precedence is Gradle property, then environment variable, then code. The source of every applied
 * field is retained for the debug panel. An invalid value is an error, not a fallback.
 */
object UiKitLaunchResolver {

    fun resolve(
        base: UiKitLaunch = UiKitInitial.launch,
        environment: Map<String, String> = System.getenv(),
        properties: Map<String, String> = systemProperties(),
    ): UiKitLaunchResult {
        val effective = UiKitEffectiveLaunch(
            launch = base,
            sources = emptyMap(),
        )
        val applied = mutableMapOf<String, UiKitOverrideSource>()
        var launch = base

        for (field in UiKitOverrides.fields) {
            val property = properties[UiKitOverrides.propertyName(field)]
            val environmentValue = environment[UiKitOverrides.environmentName(field)]
            val raw = property ?: environmentValue ?: continue
            val source = if (property != null) {
                UiKitOverrideSource.GradleProperty
            } else {
                UiKitOverrideSource.Environment
            }
            val parsed = parse(field, raw.trim(), launch)
            if (parsed is FieldResult.Invalid) {
                return UiKitLaunchResult.Invalid(
                    field = field,
                    raw = raw,
                    hint = parsed.hint,
                    fallback = UiKitEffectiveLaunch(launch = base, sources = applied.toMap()),
                )
            }
            launch = (parsed as FieldResult.Valid).launch
            applied[field] = source
        }

        return UiKitLaunchResult.Resolved(
            effective = UiKitEffectiveLaunch(launch = launch, sources = applied.toMap()),
        )
    }

    private fun parse(field: String, raw: String, launch: UiKitLaunch): FieldResult = when (field) {
        "section" -> UiKitSection.fromId(raw)
            ?.let { FieldResult.Valid(launch.copy(section = it)) }
            ?: FieldResult.Invalid("expected one of ${UiKitSection.ids.joinToString()}")

        "id" -> if (raw.isNotBlank()) {
            FieldResult.Valid(launch.copy(id = raw))
        } else {
            FieldResult.Invalid("the id must not be blank")
        }

        "state" -> if (raw.isNotBlank()) {
            FieldResult.Valid(launch.copy(state = raw))
        } else {
            FieldResult.Invalid("the state must not be blank")
        }

        "appearance" -> parseEnum<HbAppearance>(raw)
            ?.let { FieldResult.Valid(launch.copy(appearance = it)) }
            ?: FieldResult.Invalid("expected one of ${HbAppearance.entries.joinToString()}")

        "density" -> parseEnum<HbDensity>(raw)
            ?.let { FieldResult.Valid(launch.copy(density = it)) }
            ?: FieldResult.Invalid("expected one of ${HbDensity.entries.joinToString()}")

        "width" -> raw.toIntOrNull()
            ?.takeIf { it in UiKitLaunch.MinWidth..UiKitLaunch.MaxWidth }
            ?.let { FieldResult.Valid(launch.copy(width = it)) }
            ?: FieldResult.Invalid(
                "expected an integer between ${UiKitLaunch.MinWidth} and ${UiKitLaunch.MaxWidth}",
            )

        "rtl" -> parseBoolean(raw)
            ?.let { FieldResult.Valid(launch.copy(rtl = it)) }
            ?: FieldResult.Invalid("expected true or false")

        "reduced-motion" -> parseBoolean(raw)
            ?.let { FieldResult.Valid(launch.copy(reducedMotion = it)) }
            ?: FieldResult.Invalid("expected true or false")

        else -> FieldResult.Invalid("unknown field")
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String): T? =
        enumValues<T>().firstOrNull { it.name.equals(raw, ignoreCase = true) }

    private fun parseBoolean(raw: String): Boolean? = when (raw.lowercase()) {
        "true" -> true
        "false" -> false
        else -> null
    }

    private fun systemProperties(): Map<String, String> =
        System.getProperties().entries.associate { (key, value) -> key.toString() to value.toString() }

    private sealed interface FieldResult {
        data class Valid(val launch: UiKitLaunch) : FieldResult
        data class Invalid(val hint: String) : FieldResult
    }
}
