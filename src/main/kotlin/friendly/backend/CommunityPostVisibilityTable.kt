package friendly.backend

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.minus
import org.jetbrains.exposed.v1.core.plus
import org.jetbrains.exposed.v1.r2dbc.batchUpsert
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.update

object CommunityPostVisibilityTable : Table("community_post_visibility") {
    val postIdColumn = long("post_id")
    val userIdColumn = long("user_id")
    val referenceCounterColumn = long("reference_counter")

    override val primaryKey = PrimaryKey(postIdColumn, userIdColumn)

    suspend fun upsertBatch(postId: CommunityPostId, userIds: Set<UserId>) {
        batchUpsert(
            data = userIds,
            onUpdate = { statement ->
                statement[referenceCounterColumn] = referenceCounterColumn + 1
            },
        ) { userId ->
            this[postIdColumn] = postId.long
            this[userIdColumn] = userId.long
            this[referenceCounterColumn] = 1
        }
    }

    suspend fun decrement(postId: CommunityPostId, userIds: Set<UserId>) {
        val rawIds = userIds.map { userId -> userId.long }
        update(
            where = {
                (postIdColumn eq postId.long) and (userIdColumn inList rawIds)
            },
        ) { statement ->
            statement[referenceCounterColumn] = referenceCounterColumn - 1
        }
    }

    suspend fun deleteZeros(postId: CommunityPostId, userIds: Set<UserId>) {
        val rawIds = userIds.map { userId -> userId.long }
        deleteWhere {
            (postIdColumn eq postId.long) and
                (userIdColumn inList rawIds) and
                (referenceCounterColumn lessEq 0)
        }
    }
}
