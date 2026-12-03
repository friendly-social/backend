package friendly.backend

import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.batchInsert
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.update

object NotificationsTable : Table("notifications") {
    private val idColumn = long("id").autoIncrement()
    private val typeColumn = enumeration<Type>("type")
    private val toIdColumn = long("to_id")
    private val isPendingColumn = bool("is_pending").default(true)

    private val newRequestFromIdColumn =
        long("new_request_from_id").nullable()
    private val newRequestIsMutualColumn =
        bool("new_request_is_mutual").nullable()

    private val newReplyPostIdColumn =
        long("new_reply_post_id").nullable()

    private val mentionPostIdColumn =
        long("mention_post_id").nullable()

    override val primaryKey = PrimaryKey(idColumn)

    suspend fun insertBatch(
        payloads: List<NotificationPayload>,
    ): List<NotificationEntry> = batchInsert(payloads) { payload ->
        val statement = this
        statement[toIdColumn] = payload.toId.long
        when (payload) {
            is NewRequest -> {
                statement[typeColumn] = Type.NewRequest
                statement[newRequestFromIdColumn] = payload.fromId.long
                statement[newRequestIsMutualColumn] = payload.isMutual
            }
            is NewReply -> {
                statement[typeColumn] = Type.NewReply
                statement[newReplyPostIdColumn] = payload.postId.long
            }
            is Mention -> {
                statement[typeColumn] = Type.Mention
                statement[mentionPostIdColumn] = payload.postId.long
            }
        }
    }.map { row -> row.toEntry() }

    suspend fun selectPending(): List<NotificationEntry> = selectAll()
        .where { isPendingColumn eq true }
        .map { row -> row.toEntry() }
        .toList()

    suspend fun selectById(id: NotificationId): NotificationEntry? = selectAll()
        .where { idColumn eq id.long }
        .map { row -> row.toEntry() }
        .firstOrNull()

    suspend fun markAsSent(id: NotificationId) {
        update({ idColumn eq id.long }) { statement ->
            statement[isPendingColumn] = false
        }
    }

    suspend fun deleteReplies(id: CommunityPostId) {
        deleteWhere { newReplyPostIdColumn eq id.long }
    }

    suspend fun deleteMentions(id: CommunityPostId) {
        deleteWhere { newReplyPostIdColumn eq id.long }
    }

    private fun ResultRow.toEntry(): NotificationEntry {
        val id = NotificationId(this[idColumn])
        val toId = UserId(this[toIdColumn])
        return when (this[typeColumn]) {
            NewRequest -> {
                val fromId = this[newRequestFromIdColumn]
                    ?.let(::UserId)
                    ?: error("Invalid ResultRow")
                val isMutual = this[newRequestIsMutualColumn]
                    ?: error("Invalid ResultRow")
                NotificationEntry.NewRequest(id, toId, fromId, isMutual)
            }
            NewReply -> {
                val postId = this[newReplyPostIdColumn]
                    ?.let(::CommunityPostId)
                    ?: error("Invalid ResultRow")
                NotificationEntry.NewReply(id, toId, postId)
            }
            Mention -> {
                val postId = this[mentionPostIdColumn]
                    ?.let(::CommunityPostId)
                    ?: error("Invalid ResultRow")
                NotificationEntry.Mention(id, toId, postId)
            }
        }
    }

    enum class Type {
        NewRequest,
        NewReply,
        Mention,
    }
}
