package io.github.aequicor.heartbeat.features.aistudio.ui.components.plantuml

import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plantuml_class
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plantuml_comment
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plantuml_divider
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plantuml_group
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plantuml_lifecycle
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plantuml_message
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plantuml_note
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plantuml_participant
import org.jetbrains.compose.resources.DrawableResource

/** Source elements the PlantUML editor can insert at the caret. */
internal enum class PlantUmlTool(val label: String, val hint: String, val icon: DrawableResource) {

    Participant("Участник", "Объявить участника, актора или базу данных", Res.drawable.plantuml_participant),
    Message("Сообщение", "Добавить стрелку между участниками", Res.drawable.plantuml_message),
    Note("Заметка", "Добавить заметку над участником или рядом с ним", Res.drawable.plantuml_note),
    Group("Блок", "Обернуть шаги в alt, opt, loop, par или group", Res.drawable.plantuml_group),
    Lifecycle("Активация", "Активировать, создать или удалить участника", Res.drawable.plantuml_lifecycle),
    Divider("Разделитель", "Разделить диаграмму подписанной линией", Res.drawable.plantuml_divider),
    Class("Класс", "Добавить класс, интерфейс, перечисление или абстрактный класс", Res.drawable.plantuml_class),
    Comment("Комментарий", "Добавить строку комментария в исходник", Res.drawable.plantuml_comment),
}
