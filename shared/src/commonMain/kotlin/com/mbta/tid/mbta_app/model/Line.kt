package com.mbta.tid.mbta_app.model

import kotlin.experimental.ExperimentalObjCName
import kotlin.native.ObjCName
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
public data class Line(
    override val id: Id,
    val color: String,
    @SerialName("long_name") val longName: String,
    @SerialName("short_name") val shortName: String,
    @SerialName("sort_order") val sortOrder: Int,
    @SerialName("text_color") val textColor: String,
) : BackendObject<Line.Id> {
    @Serializable(with = Id.Serializer::class)
    public data class Id
    @OptIn(ExperimentalObjCName::class)
    constructor(@param:ObjCName(swiftName = "_") override val idText: String) : LineOrRoute.Id() {
        override fun toString(): String = idText

        internal object Serializer : KSerializer<Id> {
            override val descriptor =
                PrimitiveSerialDescriptor(Id::class.qualifiedName!!, PrimitiveKind.STRING)

            override fun serialize(encoder: Encoder, value: Id) = encoder.encodeString(value.idText)

            override fun deserialize(decoder: Decoder): Id = Id(decoder.decodeString())
        }
    }

    /** Grouped lines are displayed as though they are different branches of a single route. */
    val isGrouped: Boolean = this.id in groupedIds

    internal companion object {
        val groupedIds = setOf(Id("line-Green"), Id("line-SLWaterfront"), Id("line-SLWashington"))

        val routeToLineOverride: Map<Route.Id, Id> =
            mapOf(
                Pair(Route.Id("Green-B"), Id("line-Green")),
                Pair(Route.Id("Green-C"), Id("line-Green")),
                Pair(Route.Id("Green-D"), Id("line-Green")),
                Pair(Route.Id("Green-E"), Id("line-Green")),
                Pair(Route.Id("741"), Id("line-SLWaterfront")),
                Pair(Route.Id("742"), Id("line-SLWaterfront")),
                Pair(Route.Id("743"), Id("line-SLWaterfront")),
                Pair(Route.Id("746"), Id("line-SLWaterfront")),
                Pair(Route.Id("751"), Id("line-SLWashington")),
                Pair(Route.Id("749"), Id("line-SLWashington")),
            )
    }
}
