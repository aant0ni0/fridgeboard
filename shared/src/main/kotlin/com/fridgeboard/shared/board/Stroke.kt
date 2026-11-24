package com.fridgeboard.shared.board

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

// One whole line drawn on a drawing card (S3). Points are in card coordinates, 0–CARD_SIZE on both axes.
@Serializable
data class Stroke(
    val id: String,
    val points: List<StrokePoint>,
    val color: StrokeColor,
    val width: Float,
    val z: Long,
)

// Written as [x, y], which keeps long strokes short in JSON (D50).
@Serializable(with = StrokePointSerializer::class)
data class StrokePoint(val x: Int, val y: Int)

@Serializable
enum class StrokeColor {
    BLACK,
    RED,
    BLUE,
    GREEN,
}

object StrokePointSerializer : KSerializer<StrokePoint> {
    private val coordinatesSerializer = ListSerializer(Int.serializer())

    override val descriptor: SerialDescriptor = coordinatesSerializer.descriptor

    override fun serialize(encoder: Encoder, value: StrokePoint) {
        encoder.encodeSerializableValue(coordinatesSerializer, listOf(value.x, value.y))
    }

    override fun deserialize(decoder: Decoder): StrokePoint {
        val coordinates = decoder.decodeSerializableValue(coordinatesSerializer)
        if (coordinates.size != 2) throw SerializationException("A stroke point needs exactly x and y")
        return StrokePoint(x = coordinates[0], y = coordinates[1])
    }
}
