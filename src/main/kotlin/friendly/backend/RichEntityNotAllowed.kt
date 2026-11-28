package friendly.backend

data class RichEntityNotAllowed(val id: RichEntityId, val reason: Reason) {
    fun serializable(): RichEntityNotAllowedSerializable =
        RichEntityNotAllowedSerializable(
            id = id.serializable(),
            reason = reason.serializable(),
        )

    sealed interface Reason {
        fun serializable(): RichEntityNotAllowedSerializable.Reason
    }

    sealed interface Mention : Reason {
        override fun serializable(): RichEntityNotAllowedSerializable.Mention

        data object NotFound : Mention {
            override fun toString(): String =
                "RichEntityNotAllowedSerializable.Mention.NotFound"

            @Suppress("ktlint:standard:max-line-length")
            override fun serializable(): RichEntityNotAllowedSerializable.Mention.NotFound =
                RichEntityNotAllowedSerializable.Mention.NotFound
        }
    }
}
