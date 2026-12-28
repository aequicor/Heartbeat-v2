package io.github.aequicor.heartbeat.features.aistudio.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun rememberListChoiceStore(id: String): ComposerListChoiceStore {
    val context = LocalContext.current.applicationContext
    return remember(context, id) {
        val preferences = context.getSharedPreferences("composer-list-styles", Context.MODE_PRIVATE)
        ComposerListChoiceStore(
            read = { preferences.getString(id, null) },
            write = { preferences.edit().putString(id, it).apply() },
        )
    }
}
