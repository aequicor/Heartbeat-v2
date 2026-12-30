package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class WizardAssistantProfileTest {

    private val original = Experiment("project", engine = "default-engine", model = "model")
    private val generation = EngineProfile("hypotheses-engine", "writer", effort = "low")
    private val protocol = WizardAgentProtocol

    @Test
    fun changingOnlyTheAssistantDoesNotPinOrChangeGeneration() {
        val reply = change(original, """"assistant":{"engine":"side-engine","model":"chat"}""").getOrThrow()
        assertEquals(original.copy(assistant = EngineProfile("side-engine", "chat")), reply.draft)
        assertNull(reply.draft.generation)
        assertEquals(original.generationProfile, reply.draft.generationProfile)
        assertEquals("Для диалога", reply.reasons["assistant"])
        assertNull(original.assistant)
    }

    @Test
    fun changingGenerationPinsTheExistingAssistantAndOtherInheritedRoles() {
        val input = original.copy(generation = generation)
        val reply = change(input, """"generation":{"model":"new-writer"}""").getOrThrow()
        assertEquals(generation.copy(model = "new-writer", effort = ""), reply.draft.generationProfile)
        assertEquals(generation, reply.draft.assistant)
        assertEquals(generation, reply.draft.criteriaProfile)
        assertEquals(generation, reply.draft.preparationProfile)
        assertEquals(input.executionProfile, reply.draft.executionProfile)
        assertEquals(input.assessmentProfile, reply.draft.assessmentProfile)
    }

    @Test
    fun changesToBothRolesStartFromTheirOwnExistingProfiles() {
        val assistant = EngineProfile("chat", "dialogue", effort = "high", mode = "read-only")
        val input = original.copy(generation = generation, assistant = assistant)
        val changes = """"generation":{"model":"updated"},"assistant":{"effort":"low"}"""
        val reply = change(input, changes).getOrThrow()
        assertEquals(generation.copy(model = "updated", effort = ""), reply.draft.generationProfile)
        assertEquals(assistant.copy(effort = "low"), reply.draft.assistantProfile)
        assertEquals(input, change(input, """"assistant":{"effort":"high"}""").getOrThrow().draft)
    }

    @Test
    fun engineSwitchClearsDependentSettingsAndOnlyChatSupportsSubagentEffort() {
        val old = EngineProfile("engine", "one", "high", "plan", mapOf("fast" to "true"), "high")
        val input = original.copy(assistant = old)
        val changed = change(input, """"assistant":{"engine":"other"}""").getOrThrow()
        assertEquals(EngineProfile("other"), changed.draft.assistant)
        val selected = change(input, """"assistant":{"model":"two","subagentEffort":"low"}""").getOrThrow()
        assertEquals(EngineProfile("engine", "two", mode = "plan", subagentEffort = "low"), selected.draft.assistant)
        assertTrue(change(input, """"generation":{"subagentEffort":"low"}""").isFailure)
    }

    @Test
    fun readAndInitialContextShowTheEffectiveProfileWithoutPrivateOptions() {
        val input = original.copy(generation = generation.copy(options = mapOf("token" to "sensitive-value")))
        val request = protocol.prompt(input, null, "Какой движок выбран для чата?")
        val context = Json.parseToJsonElement(request.body.substringAfter('\n')).jsonObject
        val profiles = context.getValue("profiles").jsonObject
        assertEquals(profiles["generation"], profiles["assistant"])
        assertFalse("sensitive-value" in request.body)
        val custom = input.copy(assistant = EngineProfile("side-engine"))
        val read = WizardReply(WizardKind.Read, "Сверяю настройки", custom, target = "profiles")
        val data = Json.parseToJsonElement(protocol.read(read, custom, null)).jsonObject
        val response = Json.parseToJsonElement(data.getValue("content").jsonPrimitive.content).jsonObject
        assertEquals("side-engine", response.getValue("assistant").jsonObject.getValue("engine").jsonPrimitive.content)
        assertFalse("sensitive-value" in response.toString())
    }

    @Test
    fun invalidAssistantSettingsAreRejectedByBothTheProtocolAndReviewValidator() {
        assertTrue(change(original, """"assistant":{"engine":""}""").isFailure)
        assertTrue(change(original, """"assistant":{"writeInProject":true}""").isFailure)
        val invalid = original.copy(assistant = EngineProfile("invalid\nengine"))
        assertTrue(protocol.validate(original, invalid).isFailure)
    }

    private fun change(input: Experiment, profiles: String): Result<WizardReply> = protocol.parse(
        """
        {"kind":"Proposal","message":"Предлагаю изменить настройки",
         "changes":{"profiles":{$profiles}},"reasons":{"profiles":"Для диалога"}}
        """, input,
    )
}
