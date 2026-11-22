package friendly.backend

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
sealed interface CommunityPostDetailsSerializable {
    val id: CommunityPostIdSerializable
    val accessHash: CommunityPostAccessHashSerializable
    val instant: Instant
    val private: Boolean
    val replyPreviews: List<UserDetailsSerializable>
    val newUnreadId: CommunityPostIdSerializable?
    val sharedBy: List<UserDetailsSerializable>

    fun typed(): CommunityPostDetails

    @SerialName("plain")
    @Serializable
    data class Plain(
        override val id: CommunityPostIdSerializable,
        override val accessHash: CommunityPostAccessHashSerializable,
        override val instant: Instant,
        override val private: Boolean,
        override val replyPreviews: List<UserDetailsSerializable>,
        override val newUnreadId: CommunityPostIdSerializable?,
        override val sharedBy: List<UserDetailsSerializable>,
        val rich: RichDetailsSerializable,
        val text: CommunityPostTextSerializable,
        val owner: UserDetailsSerializable,
        val edited: Boolean,
    ) : CommunityPostDetailsSerializable {
        override fun typed(): CommunityPostDetails.Plain =
            CommunityPostDetails.Plain(
                id = id.typed(),
                accessHash = accessHash.typed(),
                instant = instant,
                private = private,
                replyPreviews = replyPreviews.map { preview ->
                    preview.typed()
                },
                newUnreadId = newUnreadId?.typed(),
                sharedBy = sharedBy.map { user -> user.typed() },
                rich = rich.typed(),
                text = text.typed(),
                owner = owner.typed(),
                edited = edited,
            )
    }

    @SerialName("deleted")
    @Serializable
    data class Deleted(
        override val id: CommunityPostIdSerializable,
        override val accessHash: CommunityPostAccessHashSerializable,
        override val instant: Instant,
        override val private: Boolean,
        override val replyPreviews: List<UserDetailsSerializable>,
        override val newUnreadId: CommunityPostIdSerializable?,
        override val sharedBy: List<UserDetailsSerializable>,
    ) : CommunityPostDetailsSerializable {
        override fun typed(): CommunityPostDetails.Deleted =
            CommunityPostDetails.Deleted(
                id = id.typed(),
                accessHash = accessHash.typed(),
                instant = instant,
                private = private,
                replyPreviews = replyPreviews.map { preview ->
                    preview.typed()
                },
                newUnreadId = newUnreadId?.typed(),
                sharedBy = sharedBy.map { user -> user.typed() },
            )
    }
}
