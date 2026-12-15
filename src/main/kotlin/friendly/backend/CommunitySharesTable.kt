package friendly.backend

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.longParam
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.upsert

object CommunitySharesTable : Table("community_shares") {
    val idColumn = long("id").autoIncrement()
    val postIdColumn = long("post_id")
    val userIdColumn = long("user_id")

    override val primaryKey = PrimaryKey(postIdColumn, userIdColumn)

    suspend fun upsert(userId: UserId, postId: CommunityPostId) {
        upsert { statement ->
            statement[postIdColumn] = postId.long
            statement[userIdColumn] = userId.long
        }
    }

    suspend fun selectByPostIds(
        fromId: UserId,
        ids: List<CommunityPostId>,
    ): Map<CommunityPostId, List<UserId>> {
        val rawIds = ids.map { id -> id.long }
        return selectAll()
            .where {
                (postIdColumn inList rawIds) and (
                    FriendsTable.areFriends(
                        first = longParam(fromId.long),
                        second = userIdColumn,
                    ) or (
                        userIdColumn eq fromId.long
                        )
                    )
            }
            .orderBy(idColumn, DESC)
            .limit(10)
            .toList()
            .groupBy(
                keySelector = { row -> CommunityPostId(row[postIdColumn]) },
                valueTransform = { row -> UserId(row[userIdColumn]) },
            )
    }

    suspend fun delete(postId: CommunityPostId, userId: UserId) {
        deleteWhere {
            (postIdColumn eq postId.long) and (userIdColumn eq userId.long)
        }
    }
}
