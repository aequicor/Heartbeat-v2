package io.github.aequicor.heartbeat.uikitsandbox.launch

import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbDensity

/**
 * The single place where the default route of the catalog is set.
 *
 * Change [launch] and restart the sandbox to open another element, state or set of typed initial
 * parameters. The Gradle property and environment override in [UiKitLaunchResolver] is for CI and
 * automation only; the code default stays authoritative and is always shown in the debug panel.
 */
object UiKitInitial {

    const val UpdatedAt: String = "2026-06-15"

    val launch: UiKitLaunch = UiKitLaunch(
        section = UiKitSection.Components,
        id = "tool-call-card",
        state = "default",
        params = mapOf(
            "expanded" to UiKitParamValue.Toggle(true),
            "tool" to UiKitParamValue.Text("read_file"),
            "target" to UiKitParamValue.Text("src/main/kotlin/…/AuroraWorkTimeline.kt"),
            "duration" to UiKitParamValue.Number(420),
        ),
        appearance = HbAppearance.System,
        density = HbDensity.Dense,
        width = UiKitLaunch.DefaultWidth,
        rtl = false,
        reducedMotion = false,
    )
}
