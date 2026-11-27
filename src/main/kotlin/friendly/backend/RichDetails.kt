package friendly.backend

data class RichDetails(val markdown: String, val entities: Entities) {
    typealias Entities = Map<RichEntityId, Entity>

    fun serializable(): RichDetailsSerializable = RichDetailsSerializable(
        markdown = markdown,
        entities = entities.entries.associate { (key, value) ->
            key.serializable() to value.serializable()
        },
    )

    sealed interface Entity {
        fun serializable(): RichDetailsSerializable.Entity
    }

    data class Mention(val user: UserDetails) : Entity {
        override fun serializable(): RichDetailsSerializable.Mention =
            RichDetailsSerializable.Mention(
                user = user.serializable(),
            )
    }
}
