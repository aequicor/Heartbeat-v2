package io.github.aequicor.heartbeat.features.aistudio.domain.model

internal sealed interface EditedCopyContent {

    val bytes: ByteArray

    class PlantUml(override val bytes: ByteArray) : EditedCopyContent

    class Mermaid(override val bytes: ByteArray) : EditedCopyContent

    class Png(override val bytes: ByteArray) : EditedCopyContent
}
