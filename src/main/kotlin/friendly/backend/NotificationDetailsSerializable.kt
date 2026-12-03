package friendly.backend

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface NotificationDetailsSerializable {
    fun typed(): NotificationDetails

    @Serializable
    @SerialName("new_request")
    data class NewRequest(
        val from: UserDetailsSerializable,
        val isMutual: Boolean,
    ) : NotificationDetailsSerializable {
        override fun typed(): NotificationDetails.NewRequest =
            NotificationDetails.NewRequest(
                from = from.typed(),
                isMutual = isMutual,
            )
    }

    @Serializable
    @SerialName("new_reply")
    data class NewReply(val post: CommunityPostDetailsSerializable.Plain) :
        NotificationDetailsSerializable {
        override fun typed(): NotificationDetails.NewReply =
            NotificationDetails.NewReply(
                post = post.typed(),
            )
    }

    @Serializable
    @SerialName("mention")
    data class Mention(val post: CommunityPostDetailsSerializable.Plain) :
        NotificationDetailsSerializable {
        override fun typed(): NotificationDetails.Mention =
            NotificationDetails.Mention(
                post = post.typed(),
            )
    }
}
