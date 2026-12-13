package io.github.aequicor.heartbeat.uikitsandbox.launch

import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbDensity

/**
 * Explicit entry point of the catalog. Every field is typed; the route is `section/id` plus the
 * preview state and the typed initial parameters. The default value lives only in
 * [UiKitInitial.launch].
 */
data class UiKitLaunch(
    val section: UiKitSection,
    val id: String,
    val state: String,
    val params: Map<String, UiKitParamValue> = emptyMap(),
    val appearance: HbAppearance = HbAppearance.System,
    val density: HbDensity = HbDensity.Dense,
    val width: Int = DefaultWidth,
    val rtl: Boolean = false,
    val reducedMotion: Boolean = false,
) {
    init {
        require(width in MinWidth..MaxWidth) {
            "UiKitLaunch width must be between $MinWidth and $MaxWidth, was $width"
        }
        require(id.isNotBlank()) { "UiKitLaunch id must not be blank" }
        require(state.isNotBlank()) { "UiKitLaunch state must not be blank" }
    }

    /** Stable route shown in the catalog, the capture and the review. */
    val route: String
        get() = "${section.id}/$id"

    fun withState(value: String): UiKitLaunch = copy(state = value)

    fun withParams(value: Map<String, UiKitParamValue>): UiKitLaunch = copy(params = value)

    companion object {
        const val DefaultWidth: Int = 1440
        const val MinWidth: Int = 320
        const val MaxWidth: Int = 3840
    }
}
