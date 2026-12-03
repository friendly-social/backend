package friendly.backend

import kotlin.time.Instant

sealed interface ActivityDetails {
    val id: ActivityId
    val instant: Instant
    val isRead: Boolean

    fun serializable(): ActivityDetailsSerializable

    data class NewReply(
        override val id: ActivityId,
        override val instant: Instant,
        override val isRead: Boolean,
        val post: CommunityPostDetails.Plain,
    ) : ActivityDetails {
        override fun serializable(): ActivityDetailsSerializable.NewReply =
            ActivityDetailsSerializable.NewReply(
                id = id.serializable(),
                instant = instant,
                isRead = isRead,
                post = post.serializable(),
            )
    }

    data class IndirectReplies(
        override val id: ActivityId,
        override val instant: Instant,
        override val isRead: Boolean,
        val post: CommunityPostDetails,
        val commonDenominator: CommunityPostDetails,
    ) : ActivityDetails {
        @Suppress("ktlint:standard:max-line-length")
        override fun serializable(): ActivityDetailsSerializable.IndirectReplies =
            ActivityDetailsSerializable.IndirectReplies(
                id = id.serializable(),
                instant = instant,
                isRead = isRead,
                post = post.serializable(),
                commonDenominator = commonDenominator.serializable(),
            )
    }

    data class NewRequest(
        override val id: ActivityId,
        override val instant: Instant,
        override val isRead: Boolean,
        val from: UserDetails,
        val isMutual: Boolean,
    ) : ActivityDetails {
        override fun serializable(): ActivityDetailsSerializable.NewRequest =
            ActivityDetailsSerializable.NewRequest(
                id = id.serializable(),
                instant = instant,
                isRead = isRead,
                from = from.serializable(),
                isMutual = isMutual,
            )
    }

    data class Mention(
        override val id: ActivityId,
        override val instant: Instant,
        override val isRead: Boolean,
        val from: UserDetails,
        val post: CommunityPostDetails.Plain,
    ) : ActivityDetails {
        override fun serializable(): ActivityDetailsSerializable.Mention =
            ActivityDetailsSerializable.Mention(
                id = id.serializable(),
                instant = instant,
                isRead = isRead,
                from = from.serializable(),
                post = post.serializable(),
            )
    }
}
