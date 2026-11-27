package friendly.backend

data class CommunityPostRichPayload private constructor(
    val asRichPayload: RichPayload,
) {
    val markdown: String get() = asRichPayload.markdown
    val entities: RichPayload.Entities get() = asRichPayload.entities

    fun serializable(): CommunityPostRichPayloadSerializable {
        val entities =
            entities.entries.associate { (key, value) ->
                key.serializable() to value.serializable()
            }
        return CommunityPostRichPayloadSerializable(
            markdown = markdown,
            entities = entities,
        )
    }

    sealed interface Of {
        data class Fail(val message: String) : Of
        data class Ok(val payload: CommunityPostRichPayload) : Of
    }

    companion object {
        val MaxLength: Int = 10_240
        val MaxEntities: Int = 1_000

        // We do not provide direct safe validator over RichEntity to avoid
        // parsing markdown when the text is too big
        fun of(
            markdown: String,
            entities: RichPayload.Entities = emptyMap(),
        ): Of {
            if (markdown.length > MaxLength) {
                return Of.Fail("Post can't be longer than $MaxLength")
            }
            if (entities.keys.size > MaxEntities) {
                return Of.Fail("Can't have more entities than $MaxEntities")
            }
            return when (val of = RichPayload.of(markdown, entities)) {
                is Fail -> Of.Fail(of.message)
                is Ok -> Of.Ok(
                    payload = CommunityPostRichPayload(
                        asRichPayload = of.payload,
                    ),
                )
            }
        }

        fun orThrow(
            markdown: String,
            entities: RichPayload.Entities = emptyMap(),
        ): CommunityPostRichPayload = when (val of = of(markdown, entities)) {
            is Ok -> of.payload
            is Fail -> error(of.message)
        }
    }
}
