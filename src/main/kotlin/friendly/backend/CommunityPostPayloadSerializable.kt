package friendly.backend

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

@Serializable
data class CommunityPostPayloadSerializable(
    val rich: CommunityPostRichPayloadSerializable,
    val replyTo: ReplyTo? = null,
    val private: Boolean = false,
) {
    fun typed(): CommunityPostPayload = when (
        val of = CommunityPostPayload.of(
            rich = rich.typed(),
            replyTo = replyTo?.typed(),
            private = private,
        )
    ) {
        is Fail -> throw SerializationException(of.message)
        is Ok -> of.payload
    }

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
