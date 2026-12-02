package io.github.aequicor.heartbeat.features.aistudio.domain.interactor

import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramDocument
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramEdit

internal interface DiagramEditorInteractor {

    fun read(source: String): Result<DiagramDocument>

    fun apply(document: DiagramDocument, edit: DiagramEdit): Result<DiagramDocument>
}
