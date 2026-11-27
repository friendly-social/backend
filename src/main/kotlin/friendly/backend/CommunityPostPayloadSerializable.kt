package friendly.backend

import kotlinx.serialization.Serializable

@Serializable
data class CommunityPostPayloadSerializable(
    val rich: CommunityPostRichPayloadSerializable,
    val replyTo: ReplyTo? = null,
) {
    fun typed(): CommunityPostPayload = CommunityPostPayload(
        rich = rich.typed(),
        replyTo = replyTo?.typed(),
    )

    @Serializable
    data class ReplyTo(
        val post: CommunityPostDescriptorSerializable,
        val continueThread: Boolean,
    ) {
        fun typed(): CommunityPostPayload.ReplyTo =
            CommunityPostPayload.ReplyTo(
                post = post.typed(),
                continueThread = continueThread,
            )
    }
}
