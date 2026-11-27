package friendly.backend

data class RichPayload private constructor(
    val markdown: String,
    val entities: Map<RichEntityId, Entity>,
) {
    typealias Entities = Map<RichEntityId, Entity>

    sealed interface Entity {
        fun serializable(): RichPayloadSerializable.Entity
    }

    data class Mention(val userId: UserId) : Entity {
        override fun serializable(): RichPayloadSerializable.Mention =
            RichPayloadSerializable.Mention(
                userId = userId.serializable(),
            )
    }

    sealed interface Of {
        data class Fail(val message: String) : Of
        data class Ok(val payload: RichPayload) : Of
    }

    companion object {
        fun of(markdown: String, entities: Entities): Of {
            val markdownEntities = when (
                val result = RichCommonmark.extractEntities(markdown)
            ) {
                is Fail -> return Of.Fail(result.message)
                is Ok -> result.entities.toSet()
            }
            val missingEntities =
                entities.keys.filter { entity -> entity !in markdownEntities } +
                    markdownEntities.filter { entity -> entity !in entities }
            if (missingEntities.isNotEmpty()) {
                return Of.Fail(
                    "Markdown entities and map of entities are not consistent. Missing entities: $missingEntities",
                )
            }
            val payload = RichPayload(markdown, entities)
            return Of.Ok(payload)
        }
    }
}
