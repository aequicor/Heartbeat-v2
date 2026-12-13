package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import java.util.Base64
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage

@Composable
internal fun ComparisonImage(
    state: SkillState,
    result: ExecutionResult?,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
) {
    val image = state.image ?: return
    if (result?.screenshotAvailable == true && state.imageExecution == result.id) {
        key(result.id) {
            SkillImageDialog(image, dispatchers) { onAction(SkillAction.ViewImage(null)) }
        }
    } else {
        SideEffect(state.imageExecution) { onAction(SkillAction.ViewImage(null)) }
    }
}

@Composable
internal fun SkillImageDialog(encoded: String, dispatchers: SkillDispatchers, onClose: () -> Unit) {
    val dispatcher = dispatchers.default
    val image by produceState<Result<ImageBitmap>?>(null, encoded) {
        value = withContext(dispatcher) {
            try {
                val bytes = Base64.getDecoder().decode(encoded)
                Result.success(SkiaImage.makeFromEncoded(bytes).use { it.toComposeImageBitmap() })
            } catch (invalid: IllegalArgumentException) {
                Result.failure(invalid)
            }
        }
    }
    SkillDialog("Снимок выбранного повтора", onClose) {
        val bitmap = image?.getOrNull()
        when {
            image == null -> SkillText("Загрузка снимка…")
            bitmap == null -> SkillText("Не удалось прочитать сохранённый снимок этого повтора.")
            else -> Image(bitmap, "Изображение из ответа агента", Modifier.fillMaxWidth())
        }
    }
}
