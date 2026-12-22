package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.ExperimentFixture
import kotlin.test.Test
import kotlin.test.assertEquals

internal class SharedPreparationInteractorTest : ExperimentFixture() {

    @Test
    fun acceptsResearchLongerThanTwelveThousandCharacters() = withAssistant { _, _, recorded, project ->
        val context = "note ".repeat(3_000)
        val reader = object : AgentDataSource by recorded {
            override suspend fun ask(
                input: Experiment,
                directory: String,
                phase: String,
                prompt: PromptMessage,
                snapshot: String?,
                execution: String?,
                onEdited: suspend (Set<String>) -> Unit,
                isolatedReview: Boolean,
                hasExecutionChanges: (suspend () -> Boolean)?,
            ): AgentDataSource.Reply = AgentDataSource.Reply(context)
        }
        val input = Experiment("project", prompt = "task", sharedPreparation = true)

        val prepared = SharedPreparationInteractor(reader).prepare(input, project.toString()).getOrThrow()

        assertEquals(context, prepared?.context)
    }
}
