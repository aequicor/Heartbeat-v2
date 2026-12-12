package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.domain.util.isSubagentToolName
import io.github.aequicor.heartbeat.features.aistudio.domain.util.subagentNameFromOutput

internal fun AiStudioScreenState.WorkEvent.isSubagentLaunch(): Boolean = title?.isSubagentToolName() == true

internal fun AiStudioScreenState.WorkEvent.subagentTitle(): String =
    detailLabel ?: details.subagentNameFromOutput() ?: "Субагент"
