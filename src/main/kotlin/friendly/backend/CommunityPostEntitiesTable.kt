package friendly.backend

import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.r2dbc.batchInsert
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.selectAll

object CommunityPostEntitiesTable : Table("community_post_entities") {
    val postIdColumn = long("post_id")
    val richIdColumn = long("rich_id")
    val typeColumn =
        enumerationByName<RichEntry.Entity.Type>("type", length = 32)
    val mentionUserIdColumn = long("mention_user_id").nullable()

    override val primaryKey = PrimaryKey(postIdColumn, richIdColumn)

    suspend fun insertBatch(
        postId: CommunityPostId,
        entities: RichPayload.Entities,
    ) {
        batchInsert(entities.entries) { (id, entity) ->
            val statement = this
            statement[postIdColumn] = postId.long
            statement[richIdColumn] = id.long
            when (entity) {
                is RichPayload.Mention -> {
                    statement[typeColumn] = RichEntry.Entity.Type.Mention
                    statement[mentionUserIdColumn] = entity.userId.long
                }
            }
        }
    }

    suspend fun selectByPostIds(ids: List<CommunityPostId>): List<Entry> {
        val rawIds = ids.map { id -> id.long }
        return selectAll()
            .where(postIdColumn inList rawIds)
            .toList()
            .map { row -> row.toEntry() }
    }

    suspend fun deleteByPostId(postId: CommunityPostId) {
        deleteWhere { postIdColumn eq postId.long }
    }

    fun ResultRow.toEntry(): Entry {
        val id = RichEntityId(this[richIdColumn])
        return Entry(
            postId = CommunityPostId(this[postIdColumn]),
            entity = when (this[typeColumn]) {
                Mention -> RichEntry.Mention(
                    id = id,
                    userId = UserId(this[mentionUserIdColumn]!!),
                )
            },
        )
    }

    data class Entry(val postId: CommunityPostId, val entity: RichEntry.Entity)
}
