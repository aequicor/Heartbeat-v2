package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import java.awt.AWTException
import java.awt.Color as AwtColor
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.Window
import java.awt.image.BufferedImage
import kotlinx.coroutines.delay
import ru.aequicor.uikit.workspace.WorkspaceColors

private const val IconSize = 32
private const val NotificationMillis = 15_000L

/** An idle recomposition, tab switch or reopening an existing review must not re-announce the pause. */
@Composable
internal fun ReviewNotification(state: SkillState) {
    val workspaceInk = WorkspaceColors.current
    val seen = remember { mutableSetOf<String>() }
    val waiting = state.waiting?.takeIf { state.busy == null }
    LaunchedEffect(waiting?.id) {
        if (waiting == null || !seen.add(waiting.id) || Window.getWindows().any { it.isFocused }) return@LaunchedEffect
        if (!SystemTray.isSupported()) return@LaunchedEffect
        val tray = SystemTray.getSystemTray()
        val image = BufferedImage(IconSize, IconSize, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.color = AwtColor(workspaceInk.Error.toArgb(), true)
            graphics.fillOval(0, 0, IconSize, IconSize)
        } finally {
            graphics.dispose()
        }
        val icon = TrayIcon(image, "Heartbeat Lab").apply { isImageAutoSize = true }
        try {
            tray.add(icon)
            val text = if (state.reviewConflict == null) "Результат готов к ручной проверке."
                else "Проверьте конфликт изменений."
            icon.displayMessage("Мастер скилов · Повтор ${waiting.number}", text, TrayIcon.MessageType.INFO)
            delay(NotificationMillis)
        } catch (_: AWTException) {
            // The desktop tray can disappear between the availability check and registration.
        } finally {
            tray.remove(icon)
        }
    }
}
