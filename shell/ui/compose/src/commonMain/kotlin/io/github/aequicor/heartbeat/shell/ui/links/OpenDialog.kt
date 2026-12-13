package io.github.aequicor.heartbeat.shell.ui.links

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbDialog
import io.github.aequicor.heartbeat.designsystem.components.HbText
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.navigation.compose.ExternalFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun OpenDialog(platform: OpenPlatform, url: String?, file: ExternalFile?, onDismiss: () -> Unit) {
    var preview by remember { mutableStateOf<OpenPreview?>(null) }
    var loading by remember { mutableStateOf(true) }
    var active by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(platform, url, file) {
        preview = safely { if (file == null) platform.website(url.orEmpty()) else platform.file(file) }
        loading = false
    }
    val item = preview
    val blocked = item == null && !loading
    val title = dialogTitle(blocked, file)
    HbDialog(
        title = title,
        onDismissRequest = { if (!active) onDismiss() },
        dismissOnClickOutside = !active,
        dismissOnBackPress = !active,
        actions = {
            HbButton(if (blocked) "Закрыть" else "Отмена", onDismiss,
                enabled = !active, variant = HbButtonVariant.Ghost)
        },
    ) {
        when {
            loading -> HbText("Подготовка предпросмотра…")
            item == null -> BlockedNotice(url)
            else -> {
                ResourcePreview(item)
                if (failed) HbText("Не удалось открыть. Проверьте доступ или выберите другое приложение.")
                OpenButtons(item, active) { action ->
                    if (!active) {
                        active = true
                        scope.launch {
                            failed = safely { item.launch(action) } == null
                            active = false
                            if (!failed) onDismiss()
                        }
                    }
                }
            }
        }
    }
}

private fun dialogTitle(blocked: Boolean, file: ExternalFile?): String = when {
    blocked -> "Открытие недоступно"
    file == null -> "Открыть ссылку"
    else -> "Открыть файл"
}

@Composable
private fun BlockedNotice(url: String?) {
    if (url == null) {
        HbText("Не удалось проверить файл. Возможно, он удалён или недоступен.")
    } else {
        HbText("Открываются только корректные HTTPS-ссылки без логина и пароля в адресе.")
    }
}

@Composable
private fun ResourcePreview(item: OpenPreview) {
    val colors = HbTheme.colors
    SelectionContainer {
        Column(
            Modifier.fillMaxWidth().background(colors.surface.subtle, HbShapes.Medium).padding(HbSpacing.M),
            verticalArrangement = Arrangement.spacedBy(HbSpacing.S),
        ) {
            HbText(item.name, style = HbTypography.Body.copy(fontWeight = FontWeight.SemiBold))
            BasicText(item.location, style = HbTypography.Detail.copy(color = colors.text.secondary))
            BasicText(item.detail, style = HbTypography.Detail.copy(color = colors.text.secondary))
            val bitmap = item.image
            val sample = item.text
            if (bitmap != null) {
                Image(bitmap, item.name, Modifier.fillMaxWidth().heightIn(max = HbAuroraLayout.FilePreviewHeight))
            } else if (sample != null) {
                BasicText(sample, style = HbTypography.Code.copy(color = colors.text.primary),
                    maxLines = PreviewLines, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (item.revealOnly) HbText("Для этого типа файла доступен только показ в папке.")
}

@Composable
private fun OpenButtons(item: OpenPreview, active: Boolean, onSelect: (OpenAction) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HbSpacing.S)) {
        if (!item.revealOnly) {
            HbButton("Открыть по умолчанию", { onSelect(OpenAction.Default) }, Modifier.fillMaxWidth(),
                enabled = !active)
            HbButton("Выбрать приложение…", { onSelect(OpenAction.Choose) }, Modifier.fillMaxWidth(),
                enabled = !active, variant = HbButtonVariant.Secondary)
        }
        val reveal = item.revealLabel
        if (reveal != null) {
            HbButton(reveal, { onSelect(OpenAction.Reveal) }, Modifier.fillMaxWidth(),
                enabled = !active, variant = HbButtonVariant.Secondary)
        }
    }
}

@Suppress("TooGenericExceptionCaught")
private suspend fun <T> safely(operation: suspend () -> T): T? = try {
    operation()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    // System exceptions can contain the unredacted path or URL. Display a safe local error.
    null
}

private const val PreviewLines = 6
