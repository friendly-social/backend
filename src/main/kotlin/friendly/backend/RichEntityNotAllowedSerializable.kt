package friendly.backend

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RichEntityNotAllowedSerializable(
    val id: RichEntityIdSerializable,
    val reason: Reason,
) {
    fun typed(): RichEntityNotAllowed = RichEntityNotAllowed(
        id = id.typed(),
        reason = reason.typed(),
    )

    @Serializable
    sealed interface Reason {
        fun typed(): RichEntityNotAllowed.Reason
    }

    @Serializable
    sealed interface Mention : Reason {
        override fun typed(): RichEntityNotAllowed.Mention

        @Serializable
        @SerialName("not_found")
        data object NotFound : Mention {
            override fun toString(): String =
                "RichEntityNotAllowed.Mention.NotFound"

            override fun typed(): RichEntityNotAllowed.Mention.NotFound =
                RichEntityNotAllowed.Mention.NotFound
        }
    }
}
