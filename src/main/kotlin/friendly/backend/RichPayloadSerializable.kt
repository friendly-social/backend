package friendly.backend

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RichPayloadSerializable(
    val markdown: String,
    val entities: Entities,
) {
    typealias Entities = Map<RichEntityIdSerializable, Entity>

    @Serializable
    sealed interface Entity {
        fun typed(): RichPayload.Entity
    }

    @SerialName("mention")
    @Serializable
    data class Mention(val userId: UserIdSerializable) : Entity {
        override fun typed(): RichPayload.Mention = RichPayload.Mention(
            userId = userId.typed(),
        )
    }
}
