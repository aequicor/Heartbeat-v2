package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.util.UUID
import java.util.prefs.Preferences

@Composable
internal actual fun rememberListChoiceStore(id: String): ComposerListChoiceStore = remember(id) {
    val key = UUID.nameUUIDFromBytes(id.toByteArray()).toString()
    val settings by lazy { Preferences.userRoot().node("io/github/aequicor/heartbeat/composer/listStyles") }
    ComposerListChoiceStore(
        read = { settings.get(key, null) },
        write = { value ->
            if (value == null) settings.remove(key)
            else if (value.length <= Preferences.MAX_VALUE_LENGTH) settings.put(key, value)
        },
    )
}
