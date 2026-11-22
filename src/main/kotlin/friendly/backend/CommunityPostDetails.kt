package friendly.backend

import kotlin.time.Instant

sealed interface CommunityPostDetails {
    val id: CommunityPostId
    val accessHash: CommunityPostAccessHash
    val instant: Instant
    val private: Boolean
    val replyPreviews: List<UserDetails>
    val newUnreadId: CommunityPostId?
    val sharedBy: List<UserDetails>

    fun serializable(): CommunityPostDetailsSerializable

    data class Plain(
        override val id: CommunityPostId,
        override val accessHash: CommunityPostAccessHash,
        override val instant: Instant,
        override val private: Boolean,
        override val replyPreviews: List<UserDetails>,
        override val newUnreadId: CommunityPostId?,
        override val sharedBy: List<UserDetails>,
        val rich: RichDetails,
        val text: CommunityPostText,
        val owner: UserDetails,
        val edited: Boolean,
    ) : CommunityPostDetails {
        override fun serializable(): CommunityPostDetailsSerializable.Plain =
            CommunityPostDetailsSerializable.Plain(
                id = id.serializable(),
                accessHash = accessHash.serializable(),
                instant = instant,
                private = private,
                replyPreviews = replyPreviews.map { preview ->
                    preview.serializable()
                },
                newUnreadId = newUnreadId?.serializable(),
                sharedBy = sharedBy.map { user -> user.serializable() },
                rich = rich.serializable(),
                text = text.serializable(),
                owner = owner.serializable(),
                edited = edited,
            )
    }

    data class Deleted(
        override val id: CommunityPostId,
        override val accessHash: CommunityPostAccessHash,
        override val instant: Instant,
        override val private: Boolean,
        override val replyPreviews: List<UserDetails>,
        override val newUnreadId: CommunityPostId?,
        override val sharedBy: List<UserDetails>,
    ) : CommunityPostDetails {
        override fun serializable(): CommunityPostDetailsSerializable.Deleted =
            CommunityPostDetailsSerializable.Deleted(
                id = id.serializable(),
                accessHash = accessHash.serializable(),
                instant = instant,
                private = private,
                sharedBy = sharedBy.map { user -> user.serializable() },
                replyPreviews = replyPreviews.map { preview ->
                    preview.serializable()
                },
                newUnreadId = newUnreadId?.serializable(),
            )
    }
}
