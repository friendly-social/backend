package friendly.backend.Sharing

import friendly.backend.CommunityPostId
import friendly.backend.UserId
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.r2dbc.Query
import org.jetbrains.exposed.v1.r2dbc.insertIgnore
import org.jetbrains.exposed.v1.r2dbc.select
import org.jetbrains.exposed.v1.r2dbc.selectAll

object SharingTable : Table("sharing") {
    private val postIdColumn = long("post_id")
    private val postAuthorIdColumn = long("post_author_id")
    private val sharedUserIdColumn = long("shared_user_id")

    override val primaryKey = PrimaryKey(postIdColumn, sharedUserIdColumn)

    suspend fun insert(payload: SharingPayload) {
        insertIgnore { statement ->
            statement[postIdColumn] = payload.postId.long
            statement[postAuthorIdColumn] = payload.postAuthorId.long
            statement[sharedUserIdColumn] = payload.sharedUserId.long
        }
    }

    fun selectPostByUserIds(from: List<UserId>): Query = select(postIdColumn)
        .where { sharedUserIdColumn inList from.map(UserId::long) }

    suspend fun selectByPostIds(
        ids: List<CommunityPostId>,
        from: List<UserId>,
    ): List<SharingEntry> {
        if (ids.isEmpty()) return emptyList()
        return selectAll()
            .where {
                (postIdColumn inList ids.map(CommunityPostId::long)) and
                    (sharedUserIdColumn inList from.map(UserId::long))
            }
            .map { row -> row.toEntry() }
            .toList()
    }

    private fun ResultRow.toEntry(): SharingEntry = SharingEntry(
        postId = CommunityPostId(this[postIdColumn]),
        postAuthorId = UserId(this[postAuthorIdColumn]),
        sharedUserId = UserId(this[sharedUserIdColumn]),
    )
}
