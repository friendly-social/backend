package friendly.backend

import kotlinx.coroutines.CoroutineStart.UNDISPATCHED
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("NotificationsService")

/**
 * NotificationsService will support any types of notifications and is a
 * high-level entry point to be used by other services. In the first
 * implementation is will use Firebase, but later this may include web-hooks and
 * other things.
 */
object NotificationsService {

    suspend fun schedule(
        context: AppContext,
        payloads: List<NotificationPayload>,
    ): List<NotificationEntry> = suspendTransaction(context.database) {
        NotificationsTable.insertBatch(payloads)
    }

    fun restoreScheduled(context: AppContext) {
        context.notifications.gracefulScope.launch {
            val pending = suspendTransaction(context.database) {
                NotificationsTable.selectPending()
            }
            for (notification in pending) {
                execute(context, notification)
            }
        }
    }

    fun executeEach(
        context: AppContext,
        notifications: List<NotificationEntry>,
    ) {
        for (notification in notifications) {
            execute(context, notification)
        }
    }

    fun execute(context: AppContext, notification: NotificationEntry) {
        context.notifications.gracefulScope.launch(start = UNDISPATCHED) {
            try {
                val tokens = suspendTransaction(context.database) {
                    TokensTable.select(notification.toId)
                }
                context.notifications.queue.execute(notification.toId) {
                    coroutineScope {
                        for (token in tokens) {
                            launch {
                                send(context, token, notification.id)
                            }
                        }
                    }
                }
                logger.info("Notification sent: $notification")
            } catch (exception: Exception) {
                logger.info("Notification error: $exception")
                throw exception
            } finally {
                markAsSent(context, notification)
            }
        }
    }

    suspend fun send(
        context: AppContext,
        token: TokensTable.Entry,
        id: NotificationId,
    ) {
        val firebaseToken = token.firebaseToken ?: return
        exponentialRetry {
            FirebaseService.send(context, firebaseToken, id)
        }
    }

    sealed interface DetailsResult {
        data object Unauthorized : DetailsResult
        data object NotFound : DetailsResult
        data class Success(val details: NotificationDetails) : DetailsResult
    }

    suspend fun details(
        context: AppContext,
        authorization: Authorization,
        id: NotificationId,
    ): DetailsResult {
        AuthService
            .authorize(context, authorization, Read)
            .onFailure { return Unauthorized }
        return suspendTransaction(context.database) {
            val notification = NotificationsTable.selectById(id)
            if (notification == null) {
                return@suspendTransaction DetailsResult.NotFound
            }
            if (notification.toId != authorization.id) {
                return@suspendTransaction DetailsResult.NotFound
            }
            val details = when (notification) {
                is NewRequest -> {
                    val ids = listOf(notification.fromId)
                    val from = UsersService
                        .detailsFromIds(context, notification.toId, ids)
                        .values.singleOrNull()
                        ?: error("User is required to be found")
                    NotificationDetails.NewRequest(from, notification.isMutual)
                }

                is NewReply -> {
                    val post = CommunityService.detailsFromIds(
                        context = context,
                        fromId = notification.toId,
                        ids = listOf(notification.postId),
                        withDeleted = false,
                    ).first() as Plain?
                    if (post == null) {
                        return@suspendTransaction NotFound
                    }
                    NotificationDetails.NewReply(post)
                }
                is Mention -> {
                    val post = CommunityService.detailsFromIds(
                        context = context,
                        fromId = notification.toId,
                        ids = listOf(notification.postId),
                        withDeleted = false,
                    ).first() as Plain?
                    if (post == null) {
                        return@suspendTransaction NotFound
                    }
                    NotificationDetails.Mention(post)
                }
            }
            DetailsResult.Success(details)
        }
    }

    private suspend inline fun exponentialRetry(block: () -> Boolean) {
        var currentTimeout = 100L
        while (true) {
            if (block()) break
            currentTimeout *= 2
            currentTimeout = currentTimeout.coerceAtMost(20_000)
            delay(currentTimeout)
        }
    }

    suspend fun markAsSent(
        context: AppContext,
        notification: NotificationEntry,
    ) {
        suspendTransaction(context.database) {
            NotificationsTable.markAsSent(notification.id)
        }
    }

    suspend fun onPostCreated(
        context: AppContext,
        fromId: UserId,
        replyTo: CommunityPostsTable.Entry?,
        id: CommunityPostId,
        rich: CommunityPostRichPayload,
    ): List<NotificationEntry> {
        val payloads = mutableListOf<NotificationPayload>()
        val reply = scheduleReply(context, fromId, replyTo, id)
        if (reply != null) {
            payloads += reply
        }
        payloads += scheduleMentions(context, fromId, replyTo, id, rich)
        return schedule(context, payloads)
    }

    suspend fun scheduleReply(
        context: AppContext,
        fromId: UserId,
        replyTo: CommunityPostsTable.Entry?,
        id: CommunityPostId,
    ): NotificationPayload? {
        val replyToOwnerId = replyTo?.ownerId ?: return null
        val isSelfReply = replyToOwnerId == fromId
        if (isSelfReply) return null
        return NotificationPayload.NewReply(
            toId = replyToOwnerId,
            postId = id,
        )
    }

    suspend fun scheduleMentions(
        context: AppContext,
        fromId: UserId,
        replyTo: CommunityPostsTable.Entry?,
        id: CommunityPostId,
        rich: CommunityPostRichPayload,
    ): List<NotificationPayload> {
        val replyToOwnerId = replyTo?.ownerId
        val mentions = rich.entities.values
            .filterIsInstance<RichPayload.Mention>()
        val subscribers = mentions
            .map { mention -> mention.userId }
            .toMutableSet()
        subscribers -= fromId
        if (replyToOwnerId != null) {
            subscribers -= replyToOwnerId
        }
        return subscribers.map { subscriber ->
            NotificationPayload.Mention(
                toId = subscriber,
                postId = id,
            )
        }
    }

    suspend fun onPostDeleted(context: AppContext, postId: CommunityPostId) {
        suspendTransaction(context.database) {
            NotificationsTable.deleteReplies(postId)
            NotificationsTable.deleteMentions(postId)
        }
    }
}
