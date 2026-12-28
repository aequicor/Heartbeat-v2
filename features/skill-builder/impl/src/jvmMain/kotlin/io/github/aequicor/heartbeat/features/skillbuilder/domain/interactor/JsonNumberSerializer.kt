package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer

/** The default number decoders also accept quoted numbers. Agent replies require JSON numeric literals. */
internal sealed class JsonNumberSerializer<T : Number>(
    serializer: KSerializer<T>,
) : JsonTransformingSerializer<T>(serializer) {

    override fun transformDeserialize(element: JsonElement): JsonElement {
        if (element is JsonPrimitive && element.isString) throw SerializationException("Ожидалось число.")
        return element
    }

    object Integer : JsonNumberSerializer<Int>(Int.serializer())

    object Decimal : JsonNumberSerializer<Double>(Double.serializer())
}
