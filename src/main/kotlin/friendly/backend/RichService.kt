package friendly.backend

object RichService {
    sealed interface Allowance {
        data class Fail(val notAllowed: RichEntityNotAllowed) : Allowance
        data object Ok : Allowance
    }

    suspend fun checkAllowance(
        context: AppContext,
        fromId: UserId,
        entities: RichPayload.Entities,
    ): Allowance {
        val mentions = entities.entries
            .filter { (_, payload) -> payload is RichPayload.Mention }
            .map { (id, payload) -> id to payload as RichPayload.Mention }
            .distinctBy { (_, payload) -> payload.userId }
            .associate { (id, payload) -> id to payload }
        val areFriends = FriendsService.areFriends(
            context = context,
            fromId = fromId,
            ids = mentions.values.map { mention -> mention.userId },
        )
        for ((id, mention) in mentions.entries) {
            if (mention.userId == fromId) continue
            val areFriends = areFriends.getValue(mention.userId)
            if (!areFriends) {
                val notAllowed = RichEntityNotAllowed(
                    id = id,
                    reason = RichEntityNotAllowed.Mention.NotFound,
                )
                return Allowance.Fail(notAllowed)
            }
        }
        return Allowance.Ok
    }

    suspend fun detailsFromEntries(
        context: AppContext,
        fromId: UserId,
        entries: List<RichEntry.Entity>,
    ): List<RichDetails.Entity> {
        val mentions = entries
            .filterIsInstance<RichEntry.Mention>()
        val users = UsersService.detailsFromIds(
            context = context,
            fromId = fromId,
            ids = mentions.map { mention -> mention.userId }.distinct(),
        )
        return entries.map { entry ->
            when (entry) {
                is RichEntry.Mention -> RichDetails.Mention(
                    user = users.getValue(entry.userId),
                )
            }
        }
    }
}
