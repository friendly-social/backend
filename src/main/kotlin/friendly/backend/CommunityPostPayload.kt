package friendly.backend

data class CommunityPostPayload private constructor(
    val rich: CommunityPostRichPayload,
    val replyTo: ReplyTo? = null,
    val private: Boolean = false,
) {
    fun serializable(): CommunityPostPayloadSerializable =
        CommunityPostPayloadSerializable(
            rich = rich.serializable(),
            replyTo = replyTo?.serializable(),
        )

    data class ReplyTo(
        val post: CommunityPostDescriptor,
        /**
         * True when client thinks it is about to continue thread.
         *
         * Client may have stale data, and thread could have gone further
         * without it received updates. In that case, if client says it wants to
         * continue thread, it will be continued as if client saw these updates
         * and appended their message as last.
         *
         * If thread was split into multiple threads, message is sent as a
         * direct ancestor of [replyTo].
         */
        val continueThread: Boolean,
    ) {
        fun serializable(): CommunityPostPayloadSerializable.ReplyTo =
            CommunityPostPayloadSerializable.ReplyTo(
                post = post.serializable(),
                continueThread = continueThread,
            )
    }

    sealed interface Of {
        data class Fail(val message: String) : Of
        data class Ok(val payload: CommunityPostPayload) : Of
    }

    companion object {
        fun of(
            rich: CommunityPostRichPayload,
            replyTo: ReplyTo? = null,
            private: Boolean = false,
        ): Of {
            if (private && replyTo != null) {
                return Of.Fail("Can't make replies private")
            }
            val payload = CommunityPostPayload(rich, replyTo, private)
            return Of.Ok(payload)
        }

        fun orThrow(
            rich: CommunityPostRichPayload,
            replyTo: ReplyTo? = null,
            private: Boolean = false,
        ): CommunityPostPayload = when (val of = of(rich, replyTo, private)) {
            is Fail -> error(of.message)
            is Ok -> of.payload
        }
    }
}
