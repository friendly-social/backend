package friendly.backend

sealed interface NotificationDetails {
    fun serializable(): NotificationDetailsSerializable

    data class NewRequest(val from: UserDetails, val isMutual: Boolean) :
        NotificationDetails {
        @Suppress("ktlint:standard:max-line-length")
        override fun serializable(): NotificationDetailsSerializable.NewRequest =
            NotificationDetailsSerializable.NewRequest(
                from = from.serializable(),
                isMutual = isMutual,
            )
    }

    data class NewReply(val post: CommunityPostDetails.Plain) :
        NotificationDetails {
        override fun serializable(): NotificationDetailsSerializable.NewReply =
            NotificationDetailsSerializable.NewReply(
                post = post.serializable(),
            )
    }

    data class Mention(val post: CommunityPostDetails.Plain) :
        NotificationDetails {
        override fun serializable(): NotificationDetailsSerializable.Mention =
            NotificationDetailsSerializable.Mention(
                post = post.serializable(),
            )
    }
}
