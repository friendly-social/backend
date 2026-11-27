package friendly.backend

// Actual entry is not stored in the database, but this is done for naming
// consistency with entities
data object RichEntry {
    sealed interface Entity {
        val id: RichEntityId

        enum class Type {
            Mention,
        }
    }

    data class Mention(override val id: RichEntityId, val userId: UserId) :
        RichEntry.Entity
}
