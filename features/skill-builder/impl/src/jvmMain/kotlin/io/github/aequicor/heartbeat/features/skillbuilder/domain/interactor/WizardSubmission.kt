package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ReplySubmission
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import kotlinx.serialization.json.Json

/** Only terminal replies use the tool. Read, delegation, generation and trials keep the master's existing loop. */
internal object WizardSubmission {

    const val EmptyProposal = "Proposal has no reviewable changes. Nothing has been applied. " +
        "Send the actual new values in changes, including any proposed hypotheses and criteria. " +
        "message and reasons only explain the edits. Reuse your findings. Do not repeat work or add a run. " +
        "Reply in plain text or use Answer if no edits are needed, or Question if you need clarification."

    private val kinds = listOf(WizardKind.Answer, WizardKind.Question, WizardKind.Proposal)
    private const val StringField = """{"type":"string"}"""
    private val profile = """
        "engine":$StringField,"model":$StringField,"effort":$StringField,"mode":$StringField,
        "options":{"type":"object","additionalProperties":$StringField}
    """.trimIndent()

    private fun fields(vararg names: String, type: String = StringField): String {
        val properties = names.joinToString(",") { """"$it":$type""" }
        return """{"type":"object","additionalProperties":false,"properties":{$properties}}"""
    }

    private val roles = listOf("assistant", "generation", "criteria", "preparation", "execution", "assessment")
    private val profiles = roles.joinToString(",") { role ->
        val extra = if (role == "assistant") ""","subagentEffort":$StringField""" else ""
        """"$role":{"type":"object","additionalProperties":false,"properties":{$profile$extra}}"""
    }
    private val attachmentFields = fields(
        "prompt", "expected", "hypotheses", "criteria", "preparation", "evaluation",
        type = """{"type":"array","items":$StringField}""",
    )
    private val templateFields = fields(
        "hypothesesSystem", "hypotheses", "refinement", "preparation", "criteria", "evaluation",
    )
    private val instructionFields = fields("hypotheses", "criteria", "preparation", "evaluation")

    private val schema = """
        {
          "type":"object",
          "required":["kind","message"],
          "additionalProperties":false,
          "properties":{
            "kind":{"type":"string","enum":${Json.encodeToString(kinds.map { it.name })}},
            "message":{"type":"string","minLength":1},
            "options":{"type":"array","items":{"type":"string"},"description":"Question only"},
            "changes":{
              "type":"object",
              "description":"Actual edits for Proposal. Put new field values here. Reasons alone never edit fields.",
              "additionalProperties":false,
              "properties":{
                "name":{"type":"string"},"prompt":{"type":"string"},"expected":{"type":"string"},
                "rules":{"type":"string"},"platform":{"type":"string"},"instructions":$instructionFields,
                "templates":$templateFields,"attachments":$attachmentFields,
                "profiles":{"type":"object","additionalProperties":false,"properties":{$profiles}},
                "breakpoints":{"type":"object","additionalProperties":{
                  "type":"array","items":{"type":"integer","minimum":1},"uniqueItems":true
                }},
                "hypothesesPerGeneration":{"type":"integer"},"limit":{"type":"integer"},
                "repeats":{"type":"integer"},"criteriaLimit":{"type":"integer"},
                "throughRepeatLimit":{"type":"integer"},"skipBaseline":{"type":"boolean"},
                "sharedPreparation":{"type":"boolean"},"throughHypothesesEnabled":{"type":"boolean"},
                "conflictPolicy":{"type":"string"},"transferId":{"type":["string","null"]},
                "hypotheses":{"type":"array","items":{
                  "type":"object","additionalProperties":false,"properties":{
                    "id":{"type":"string"},"name":{"type":"string"},"version":{"type":"integer"},
                    "description":{"type":"string"},"prompt":{"type":"string"},"selected":{"type":"boolean"},
                    "throughRepeatLimit":{"type":["integer","null"]},"remove":{"type":"boolean"},
                    "files":{"type":"object","additionalProperties":{"type":["string","null"]}},
                    "dropFiles":{"type":"array","items":{"type":"string"}}
                  }
                }},
                "criteria":{"type":"array","items":{
                  "type":"object","additionalProperties":false,"properties":{
                    "id":{"type":"string"},"title":{"type":"string"},"description":{"type":"string"},
                    "levels":{"type":"array","items":{"type":"string"}},"weight":{"type":"number"},
                    "gate":{"type":["integer","null"]},"remove":{"type":"boolean"}
                  }
                }}
              }
            },
            "skipPromptOnly":{"type":"boolean"},
            "run":{"type":"string","enum":${Json.encodeToString(WizardRun.entries.map { it.name })}},
            "applyResult":{"type":"string"},
            "reasons":{"type":"object","additionalProperties":{"type":"string"}}
          }
        }
    """.trimIndent()

    private val instructions = """
        You may reply directly in plain text without calling submit when there are no edits or actions.
        For structured Answer, Question or Proposal, pass the ONE object to the heartbeat submit tool.
        Do not wrap it in a string. Put run and reasons alongside changes, never inside it.
        For Proposal put actual edited values in changes. Text in message and reasons cannot modify the draft.
        If rejected, correct the indicated arguments and retry. After acceptance end the turn immediately.
        Do not repeat a submitted answer in text. If submit is unavailable, use the text JSON contract.
        Intermediate commands (Read, Delegate, GenerateHypotheses, GenerateCriteria, Trial) remain text JSON.
    """.trimIndent()

    fun create(
        input: Experiment,
        files: List<PromptAttachment>,
        transfers: List<Experiment>,
        report: ExecutionSnapshot?,
        canReview: (WizardReply) -> Boolean,
    ): ReplySubmission<WizardReply> = ReplySubmission(schema, instructions) { text ->
        WizardAgentProtocol.checkFormat(text)
        val reply = WizardAgentProtocol.parse(text, input, files, transfers, report).getOrThrow()
        require(reply.kind in kinds) { "Only Answer, Question and Proposal are accepted here." }
        require(reply.kind != WizardKind.Proposal || canReview(reply)) { EmptyProposal }
        require(!reply.message.trim().equals("placeholder", ignoreCase = true)) {
            "Replace placeholder with a meaningful message for the user."
        }
        reply
    }
}
