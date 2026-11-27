package friendly.backend

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RichDetailsSerializable(
    val markdown: String,
    val entities: Entities,
) {
    typealias Entities = Map<RichEntityIdSerializable, Entity>

    fun typed(): RichDetails = RichDetails(
        markdown = markdown,
        entities = entities.entries.associate { (key, value) ->
            key.typed() to value.typed()
        },
    )

    @Serializable
    sealed interface Entity {
        fun typed(): RichDetails.Entity
    }

    @SerialName("mention")
    @Serializable
    data class Mention(val user: UserDetailsSerializable) : Entity {
        override fun typed(): RichDetails.Mention = RichDetails.Mention(
            user = user.typed(),
        )
    }
}
