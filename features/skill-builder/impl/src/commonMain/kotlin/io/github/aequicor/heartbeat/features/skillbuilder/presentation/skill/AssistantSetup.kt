package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import kotlinx.serialization.Serializable

/** Scope of one user-requested setup. Old transcripts, model output and attachments never grant work. */
@Serializable
internal data class AssistantSetup(
    val goal: String,
    val clarifications: List<String> = listOf(),
) {

    companion object {

        private val setup = Regex(
            """^(?:(?:пожалуйста,?|давай|можешь|можете|прошу|please|can you|could you)\s+)*""" +
                """(?:(?:полностью|полноценно|заново|с нуля|мне|весь|этот|новый|текущий|мой)\s+)*""" +
                """(?:(?:настрой(?:те)?|настроить|подготовь(?:те)?|создай(?:те)?|собери(?:те)?)\s+""" +
                """(?:(?:полностью|полноценно|заново|с нуля|мне|весь|этот|новый|текущий|мой)\s+)*эксперимент""" +
                """|(?:set up|configure|prepare|create)\s+(?:(?:an?|the|this|new|full|whole)\s+)*""" +
                """experiment)(?!\p{L})""",
            RegexOption.IGNORE_CASE,
        )

        private val narrow = Regex(
            """(?:остальное\s+не\s+(?:трогай|меняй)|""" +
                """^(?:(?:измени|поменяй|поправь|исправь|уточни|change|edit)\s+)?""" +
                """(?:только|лишь|only)\s+(?:(?:исходный|the|original)\s+)?""" +
                """(?:промпт|промт|названи[ея]|поле|prompt|title)|не\s+(?:генерируй|создавай)|""" +
                """^(?:отмени|отмена|забудь|стоп|cancel|stop|forget)(?!\p{L})|leave the rest unchanged)""",
            RegexOption.IGNORE_CASE,
        )

        fun limited(text: String): Boolean = narrow.containsMatchIn(text.trim())

        fun next(active: AssistantSetup?, text: String): AssistantSetup? = when {
            limited(text) -> null
            setup.containsMatchIn(text.trim()) -> AssistantSetup(text)
            else -> active?.copy(clarifications = active.clarifications + text)
        }
    }
}
