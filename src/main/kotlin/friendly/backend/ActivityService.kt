package friendly.backend

import net.fellbaum.jemoji.EmojiManager
import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction

object ActivityService {
    sealed interface ListResult {
        data object Unauthorized : ListResult
        data object CursorInvalid : ListResult
        data class Success(val cursor: Cursor<ActivityDetails>) : ListResult
    }

    suspend fun list(
        context: AppContext,
        authorization: Authorization,
        cursorId: CursorId?,
    ): ListResult {
        AuthService
            .authorize(context, authorization, Read)
            .onFailure { return Unauthorized }
        val before = cursorId?.toActivityId {
            return CursorInvalid
        }
        return suspendTransaction(context.database) {
            val (entries, hasNext) = ActivityTable.select(
                toId = authorization.id,
                before = before,
                limit = 100,
            )
            val nextId = if (hasNext) {
                CursorId("${entries.last().id.long}")
            } else {
                null
            }
            val details = details(
                context = context,
                fromId = authorization.id,
                entries = entries,
            )
            val cursor = Cursor(details, nextId)
            ListResult.Success(cursor)
        }
    }

    sealed interface NewUnreadsResult {
        data object Unauthorized : NewUnreadsResult
        data object None : NewUnreadsResult
        data class Some(val activityId: ActivityId) : NewUnreadsResult
    }

    suspend fun newUnreads(
        context: AppContext,
        authorization: Authorization,
    ): NewUnreadsResult {
        AuthService
            .authorize(context, authorization, Read)
            .onFailure { return Unauthorized }
        return suspendTransaction(context.database) {
            val activityId = ActivityNewUnreadsTable.select(authorization.id)
            if (activityId == null) {
                NewUnreadsResult.None
            } else {
                NewUnreadsResult.Some(activityId)
            }
        }
    }

    sealed interface AcknowledgeUnreadsResult {
        data object Unauthorized : AcknowledgeUnreadsResult
        data object Ok : AcknowledgeUnreadsResult
    }

    suspend fun acknowledgeUnreads(
        context: AppContext,
        authorization: Authorization,
    ): AcknowledgeUnreadsResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return Unauthorized }
        return suspendTransaction(context.database) {
            ActivityNewUnreadsTable.deleteByUserId(authorization.id)
            AcknowledgeUnreadsResult.Ok
        }
    }

    sealed interface ReadAllResult {
        data object Unauthorized : ReadAllResult
        data object Ok : ReadAllResult
    }

    suspend fun readAll(
        context: AppContext,
        authorization: Authorization,
    ): ReadAllResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return Unauthorized }
        return suspendTransaction(context.database) {
            ActivityTable.markAllAsRead(authorization.id)
            ActivityNewUnreadsTable.deleteByUserId(authorization.id)
            ReadAllResult.Ok
        }
    }

    sealed interface ReadResult {
        data object Unauthorized : ReadResult
        data object NotFound : ReadResult
        data object Success : ReadResult
    }

    suspend fun read(
        context: AppContext,
        authorization: Authorization,
        id: ActivityId,
    ): ReadResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return Unauthorized }
        return suspendTransaction(context.database) {
            val activity = ActivityTable.selectById(listOf(id)).first()
            if (activity == null || activity.toId != authorization.id) {
                return@suspendTransaction NotFound
            }
            ActivityTable.markAsRead(id)
            ActivityNewUnreadsTable.deleteByIds(listOf(id))
            Success
        }
    }

    suspend fun details(
        context: AppContext,
        fromId: UserId,
        entries: List<ActivityEntry>,
    ): List<ActivityDetails> {
        val indirectReplies =
            entries.filterIsInstance<ActivityEntry.IndirectReplies>()
        val commonDenominators =
            findCommonDenominators(context, fromId, indirectReplies)

        val postIds = entries.flatMap { entry ->
            when (entry) {
                is Reply -> listOf(entry.postId)
                is IndirectReplies -> listOf(
                    entry.postId,
                    commonDenominators.getValue(entry.id),
                )

                is NewRequest -> emptyList()
                is Mention -> listOf(entry.postId)
            }
        }
        val userIds = entries.mapNotNull { entry ->
            when (entry) {
                is Reply -> null
                is IndirectReplies -> null
                is Mention -> null
                is NewRequest -> entry.fromId
            }
        }
        val posts = CommunityService
            .detailsFromIds(context, fromId, postIds, withDeleted = true)
            .iterator()
        val users = UsersService.detailsFromIds(
            context,
            fromId,
            userIds.distinct(),
        )
        return entries.map { entry ->
            when (entry) {
                is Reply -> ActivityDetails.NewReply(
                    id = entry.id,
                    instant = entry.instant,
                    isRead = entry.isRead,
                    post = posts.next() as Plain,
                )

                is IndirectReplies -> ActivityDetails.IndirectReplies(
                    id = entry.id,
                    instant = entry.instant,
                    isRead = entry.isRead,
                    post = posts.next() ?: error(
                        "Post can only be null if they have no replies",
                    ),
                    commonDenominator = posts.next() ?: error(
                        "Post can only be null if they have no replies",
                    ),
                )

                is NewRequest -> ActivityDetails.NewRequest(
                    id = entry.id,
                    instant = entry.instant,
                    isRead = entry.isRead,
                    from = users.getValue(entry.fromId),
                    isMutual = entry.isMutual,
                )

                is Mention -> ActivityDetails.Mention(
                    id = entry.id,
                    instant = entry.instant,
                    isRead = entry.isRead,
                    post = posts.next() as Plain,
                )
            }
        }
    }

    suspend fun findCommonDenominators(
        context: AppContext,
        fromId: UserId,
        indirectReplies: List<ActivityEntry.IndirectReplies>,
    ): Map<ActivityId, CommunityPostId> = suspendTransaction(context.database) {
        val limit = 100
        val unreads = CommunityUnreadsTable
            .selectTransitiveGroupedUnreads(
                userId = fromId,
                postIds = indirectReplies.map { entry -> entry.postId },
                limit = limit + 1,
            )
        val upstreams = CommunityPostsPathTable
            .selectUpstreamBatch(
                postIds = unreads.values.flatten(),
            )
        indirectReplies.associate local@{ entry ->
            val unreads = unreads[entry.postId].orEmpty()
            if (unreads.isEmpty()) {
                return@local entry.id to entry.postId
            }
            if (unreads.size == 1) {
                return@local entry.id to unreads.first()
            }
            var commonDenominator = entry.postId
            if (unreads.size > limit) {
                return@local entry.id to commonDenominator
            }
            var i = 0
            while (true) {
                val ancestors = unreads.map { unread ->
                    upstreams.getValue(unread).getOrNull(i)
                }
                val hasIndexOverflow = ancestors.any { ancestor ->
                    ancestor == null
                }
                if (hasIndexOverflow) break
                val hasDifferentAncestors = ancestors.distinct().size != 1
                if (hasDifferentAncestors) break
                commonDenominator = ancestors.first() ?: error(
                    "bug! if there are null ancestors, should break early",
                )
                i++
            }
            entry.id to commonDenominator
        }
    }

    suspend fun addReply(
        context: AppContext,
        toId: UserId,
        postId: CommunityPostId,
    ) {
        suspendTransaction(context.database) {
            val instant = context.clock.now()
            val reply = ActivityPayload.NewReply(toId, instant, postId)
            val activityId = ActivityTable.insert(listOf(reply)).first()
            onActivityCreated(context, mapOf(toId to activityId))
        }
    }

    suspend fun addMentions(
        context: AppContext,
        replyToOwnerId: UserId?,
        fromId: UserId,
        postId: CommunityPostId,
        rich: CommunityPostRichPayload,
    ) {
        suspendTransaction(context.database) t@{
            val mentions = rich.entities.values
                .filterIsInstance<RichPayload.Mention>()
            val subscribers = mentions
                .map { mention -> mention.userId }
                .toMutableSet()
            subscribers -= fromId
            if (replyToOwnerId != null) {
                subscribers -= replyToOwnerId
            }
            val instant = context.clock.now()
            val payload = subscribers.map { subscriber ->
                ActivityPayload.Mention(
                    toId = subscriber,
                    instant = instant,
                    postId = postId,
                )
            }
            val activityIds = ActivityTable.insert(payload).iterator()
            val activity = payload.associate { payload ->
                payload.toId to activityIds.next()
            }
            onActivityCreated(context, activity)
        }
    }

    suspend fun addIndirectReplies(
        context: AppContext,
        fromId: UserId,
        postId: CommunityPostId,
        markdown: String,
        replyToOwnerId: UserId,
    ) {
        suspendTransaction(context.database) t@{
            if (EmojiManager.isEmoji(markdown)) return@t
            val upstream = CommunityPostsPathTable.selectUpstream(postId)
            val rootId = upstream.getOrElse(0) { return@t }
            val alreadyNotifiedOnReply = ActivityTable
                .selectUnreadReplies(upstream)
                .map { reply -> reply.toId }
            val alreadyNotifiedOnMention = ActivityTable
                .selectUnreadMentions(upstream)
                .map { reply -> reply.toId }
            val subscribers = CommunitySubscribersTable.selectUsers(rootId)
                .toSet()
                .let { subscribers ->
                    subscribers - replyToOwnerId - fromId -
                        alreadyNotifiedOnReply -
                        alreadyNotifiedOnMention
                }
                .toList()
            ActivityTable.deleteIndirectRepliesByUserIds(
                toIds = subscribers,
                postId = rootId,
            )
            val instant = context.clock.now()
            val payload = subscribers.map { subscriber ->
                ActivityPayload.IndirectReplies(
                    toId = subscriber,
                    instant = instant,
                    postId = rootId,
                )
            }
            val activityIds = ActivityTable.insert(payload).iterator()
            val activity = payload.associate { payload ->
                payload.toId to activityIds.next()
            }
            onActivityCreated(context, activity)
        }
    }

    suspend fun onNewRequest(
        context: AppContext,
        fromId: UserId,
        toId: UserId,
        isMutual: Boolean,
    ) {
        suspendTransaction(context.database) {
            // mark REVERSED pair as read, because that's what was sent before
            val activityIds = ActivityTable.markNewRequestAsRead(
                toId = fromId,
                fromId = toId,
            )
            ActivityNewUnreadsTable.deleteByIds(activityIds)
            val instant = context.clock.now()
            val request = ActivityPayload.NewRequest(
                toId = toId,
                instant = instant,
                fromId = fromId,
                isMutual = isMutual,
            )
            val activityId = ActivityTable.insert(listOf(request)).first()
            onActivityCreated(context, mapOf(toId to activityId))
        }
    }

    suspend fun onNewDecline(
        context: AppContext,
        fromId: UserId,
        toId: UserId,
    ) {
        suspendTransaction(context.database) {
            // mark REVERSED pair as read, because that's what was sent before
            val activityIds = ActivityTable.markNewRequestAsRead(
                toId = fromId,
                fromId = toId,
            )
            ActivityNewUnreadsTable.deleteByIds(activityIds)
        }
    }

    suspend fun onActivityCreated(
        context: AppContext,
        activity: Map<UserId, ActivityId>,
    ) {
        suspendTransaction(context.database) {
            ActivityNewUnreadsTable.upsert(activity)
        }
    }

    suspend fun onPostCreated(
        context: AppContext,
        fromId: UserId,
        id: CommunityPostId,
        rich: CommunityPostRichPayload,
        replyTo: CommunityPostsTable.Entry?,
    ) {
        suspendTransaction(context.database) t@{
            val replyToOwnerId = replyTo?.ownerId
            addMentions(
                context = context,
                replyToOwnerId = replyToOwnerId,
                fromId = fromId,
                postId = id,
                rich = rich,
            )
            replyToOwnerId ?: return@t
            val isNotSelfReply = replyToOwnerId != fromId
            if (isNotSelfReply) {
                addReply(context, replyToOwnerId, id)
            }
            addIndirectReplies(
                context = context,
                fromId = fromId,
                postId = id,
                markdown = rich.markdown,
                replyToOwnerId = replyToOwnerId,
            )
        }
    }

    suspend fun onPostRead(
        context: AppContext,
        fromId: UserId,
        ids: List<CommunityPostId>,
    ) {
        suspendTransaction(context.database) {
            val markedMentions = ActivityTable.markMentionsAsRead(
                toId = fromId,
                postIds = ids,
            )
            val markedReplies = ActivityTable.markRepliesAsRead(
                toId = fromId,
                postIds = ids,
            )
            val rootIds = CommunityPostsPathTable.selectRootBatch(ids).values
            val hasUnreads = CommunityUnreadsTable.selectTransitiveNewUnreads(
                userId = fromId,
                postIds = rootIds.toList(),
            ).keys
            val markedIndirectReplies = ActivityTable.markIndirectRepliesAsRead(
                toId = fromId,
                postIds = rootIds.filter { rootId -> rootId !in hasUnreads },
            )
            val toDelete = markedMentions +
                markedReplies +
                markedIndirectReplies
            ActivityNewUnreadsTable.deleteByIds(activityIds = toDelete)
        }
    }

    suspend fun onPostDeleted(
        context: AppContext,
        id: CommunityPostId,
        upstream: List<CommunityPostId>,
        nullified: Boolean,
    ) {
        suspendTransaction(context.database) t@{
            ActivityTable.deleteReplies(id)
            ActivityTable.deleteMentions(id)
            if (nullified) {
                // Should be kept in history if post itself is visible
                ActivityTable.deleteIndirectReplies(id)
            }
            val rootId = upstream.firstOrNull() ?: return@t
            // Unreads were cleaned onPostDeleted, but there some
            // indirect_replies activity entries left that now point to posts
            // that don't exist anymore.
            ActivityTable.deleteIndirectRepliesWithoutUnreads(rootId)
        }
    }
}
