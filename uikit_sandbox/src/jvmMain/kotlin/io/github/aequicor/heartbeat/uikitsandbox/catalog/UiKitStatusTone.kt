package io.github.aequicor.heartbeat.uikitsandbox.catalog

import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitStatus

internal val UiKitStatus.tone: HbStatusTone
    get() = when (this) {
        UiKitStatus.Reference -> HbStatusTone.Neutral
        UiKitStatus.Ported -> HbStatusTone.Info
        UiKitStatus.Adapted -> HbStatusTone.Warning
        UiKitStatus.Native -> HbStatusTone.Success
    }
