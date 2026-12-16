package friendly.backend

import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction

object CommunityService {
    sealed interface ShareResult {
        data object Unauthorized : ShareResult
        data object NotFound : ShareResult
        data object Forbidden : ShareResult
        data object Ok : ShareResult
    }

    suspend fun share(
        context: AppContext,
        authorization: Authorization,
        post: CommunityPostDescriptor,
    ): ShareResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return Unauthorized }
        return suspendTransaction(context.database) t@{
            val entry = CommunityPostsTable
                .selectById(
                    ids = listOf(post.id),
                    withDeleted = false,
                ).first() ?: return@t ShareResult.NotFound
            if (entry.accessHash != post.accessHash) {
                return@t ShareResult.NotFound
            }
            if (entry.private) {
                return@t Forbidden
            }
            if (entry.ownerId == authorization.id) {
                return@t Forbidden
            }
            if (entry.replyTo != null) {
                return@t Forbidden
            }
            CommunitySharesTable.upsert(
                postId = post.id,
                userId = authorization.id,
            )
            CommunitySubscribersTable.upsert(
                postId = post.id,
                userId = authorization.id,
            )
            ShareResult.Ok
        }
    }

    sealed interface UnshareResult {
        data object Unauthorized : UnshareResult
        data object NotFound : UnshareResult
        data object Ok : UnshareResult
    }

    suspend fun unshare(
        context: AppContext,
        authorization: Authorization,
        post: CommunityPostDescriptor,
    ): UnshareResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return Unauthorized }
        return suspendTransaction(context.database) t@{
            val entry = CommunityPostsTable
                .selectById(
                    ids = listOf(post.id),
                    withDeleted = false,
                ).first() ?: return@t UnshareResult.NotFound
            if (entry.accessHash != post.accessHash) {
                return@t UnshareResult.NotFound
            }
            CommunitySharesTable.delete(
                postId = post.id,
                userId = authorization.id,
            )
            UnshareResult.Ok
        }
    }

    sealed interface DetailsResult {
        data object Unauthorized : DetailsResult
        data object NotFound : DetailsResult
        data class Success(
            val post: CommunityPostDetails,
            val replies: Cursor<CommunityPostReply>,
            val upstream: List<CommunityPostDetails>,
        ) : DetailsResult
    }

    suspend fun details(
        context: AppContext,
        authorization: Authorization,
        descriptor: CommunityPostDescriptor,
    ): DetailsResult {
        AuthService
            .authorize(context, authorization, Read)
            .onFailure { return Unauthorized }
        return suspendTransaction(context.database) {
            val entry = CommunityPostsTable.selectByDescriptor(
                listOf(descriptor),
                withDeleted = true,
            ).first()
            if (entry == null) {
                return@suspendTransaction DetailsResult.NotFound
            }
            val post = detailsFromEntries(
                context = context,
                fromId = authorization.id,
                entries = listOf(entry),
            ).first()
            val replies = replies(
                context = context,
                fromId = authorization.id,
                replyTo = post.id,
                after = null,
            )
            val upstream = upstream(
                context = context,
                fromId = authorization.id,
                postId = post.id,
            )
            DetailsResult.Success(
                post = post,
                replies = replies,
                upstream = upstream,
            )
        }
    }

    sealed interface PostResult {
        data object Unauthorized : PostResult
        data object NotFound : PostResult
        data class EntityNotAllowed(val notAllowed: RichEntityNotAllowed) :
            PostResult

        data class Success(val details: CommunityPostDetails.Plain) : PostResult
    }

    const val MAX_DEPTH = 1_000

    suspend fun post(
        context: AppContext,
        authorization: Authorization,
        payload: CommunityPostPayload,
    ): PostResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return Unauthorized }
        val (rich, replyTo, private) = payload
        val replyToNotFound = suspendTransaction(context.database) t@{
            if (replyTo == null) return@t false
            CommunityPostsTable
                .selectByDescriptor(listOf(replyTo.post), withDeleted = true)
                .first() == null
        }
        if (replyToNotFound) return NotFound
        val entitiesAllowance = RichService.checkAllowance(
            context = context,
            fromId = authorization.id,
            entities = rich.entities,
        )
        if (entitiesAllowance is Fail) {
            return PostResult.EntityNotAllowed(entitiesAllowance.notAllowed)
        }
        var notifications: List<NotificationEntry> = emptyList()
        val transaction = suspendTransaction(context.database) {
            adjustReplyToThreadRestartable(context, replyTo) t@{ replyTo ->
                notifications = emptyList()
                val replyToEntry = if (replyTo != null) {
                    CommunityPostsTable
                        .selectById(listOf(replyTo), withDeleted = true)
                        .first()
                        ?: error(
                            "Inconsistency: replyTo is found in " +
                                "CommunityPostsPathTable, but not found " +
                                "in CommunityPostsTable",
                        )
                } else {
                    null
                }
                val now = context.clock.now()
                val accessHash = CommunityPostAccessHash.random(context.random)
                val path = if (replyTo != null) {
                    CommunityPostsPathTable.selectUpstream(
                        postId = replyTo,
                    ).apply {
                        if (size >= MAX_DEPTH) {
                            return@t PostResult.NotFound
                        }
                    }
                } else {
                    null
                }
                val id = CommunityPostsTable.insert(
                    accessHash = accessHash,
                    ownerId = authorization.id,
                    markdown = rich.markdown,
                    instant = now,
                    private = private,
                    replyTo = replyTo,
                )
                CommunityPostEntitiesTable.insertBatch(
                    postId = id,
                    entities = rich.entities,
                )
                if (path != null && replyTo != null) {
                    CommunityPostsPathTable.insert(id, path + replyTo)
                }
                onPostCreated(
                    context = context,
                    fromId = authorization.id,
                    replyTo = replyTo,
                    id = id,
                    rich = rich,
                )
                ActivityService.onPostCreated(
                    context = context,
                    fromId = authorization.id,
                    replyTo = replyToEntry,
                    id = id,
                    rich = rich,
                )
                notifications = NotificationsService.onPostCreated(
                    context = context,
                    fromId = authorization.id,
                    replyTo = replyToEntry,
                    id = id,
                    rich = rich,
                )
                val details = detailsFromIds(
                    context = context,
                    fromId = authorization.id,
                    ids = listOf(id),
                    withDeleted = false,
                ).first() ?: error("Details are expected after post creation")
                PostResult.Success(details as Plain)
            }
        }
        NotificationsService.executeEach(context, notifications)
        return transaction
    }

    /**
     * Runs a serializable transaction, if something that was read was changed,
     * aborts and tries again.
     */
    suspend inline fun <T> adjustReplyToThreadRestartable(
        context: AppContext,
        replyTo: CommunityPostPayload.ReplyTo?,
        crossinline block: suspend (CommunityPostId?) -> T,
    ): T {
        if (replyTo == null) {
            return block(null)
        }
        if (!replyTo.continueThread) {
            return block(replyTo.post.id)
        }
        // double-check lock
        if (checkThread(replyTo.post.id) is Broken) {
            return block(replyTo.post.id)
        }
        var isBroken: Boolean = false
        var result: T? = null
        suspendTransaction(
            db = context.database,
            transactionIsolation = SERIALIZABLE,
        ) t@{
            maxAttempts = Int.MAX_VALUE

            isBroken = false
            result = null

            val thread = checkThread(replyTo.post.id)
            when (thread) {
                is Broken -> {
                    isBroken = true
                }

                is Ok -> {
                    result = block(thread.replyTo)
                }
            }
        }
        // if broken, no need for serializable transation isolation
        if (isBroken) {
            return block(replyTo.post.id)
        }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    sealed interface CheckThreadResult {
        data object Broken : CheckThreadResult
        data class Ok(val replyTo: CommunityPostId) : CheckThreadResult
    }

    suspend fun checkThread(replyTo: CommunityPostId): CheckThreadResult {
        val limit = 100
        val replies = CommunityPostsPathTable.selectReplies(
            postIds = listOf(replyTo),
            maxDepth = Long.MAX_VALUE,
            limit = limit + 1,
        )
        if (replies.size > limit) {
            return CheckThreadResult.Broken
        }
        val sorted = replies.sortedBy { entry -> entry.postDepth }
        var lastDepth: Long? = null
        for (post in sorted) {
            if (lastDepth == post.postDepth) {
                return CheckThreadResult.Broken
            }
            lastDepth = post.postDepth
        }
        val lastReplyTo = sorted.lastOrNull()?.postId ?: replyTo
        return CheckThreadResult.Ok(lastReplyTo)
    }

    suspend fun onPostCreated(
        context: AppContext,
        fromId: UserId,
        replyTo: CommunityPostId?,
        id: CommunityPostId,
        rich: CommunityPostRichPayload,
    ) {
        suspendTransaction(context.database) {
            val rootId = CommunityPostsPathTable.selectRoot(id)
            CommunityViewersTable.upsert(
                userId = fromId,
                postId = rootId ?: id,
            )
            CommunitySubscribersTable.upsert(
                userId = fromId,
                postId = rootId ?: id,
            )
            allowVisibilityToMentionedUsers(
                postId = rootId ?: id,
                rich = rich,
            )
            if (rootId != null) {
                postNewReplies(
                    context = context,
                    fromId = fromId,
                    postId = id,
                    rootId = rootId,
                )
            }
        }
    }

    suspend fun allowVisibilityToMentionedUsers(
        postId: CommunityPostId,
        rich: CommunityPostRichPayload,
    ) {
        val mentions = rich.entities.values
            .filterIsInstance<RichPayload.Mention>()
        CommunityPostVisibilityTable.upsertBatch(
            postId = postId,
            userIds = mentions.map { mention -> mention.userId }.toSet(),
        )
    }

    suspend fun postNewReplies(
        context: AppContext,
        fromId: UserId,
        postId: CommunityPostId,
        rootId: CommunityPostId,
    ) {
        val viewers = CommunityViewersTable.selectUsers(rootId)
        if (viewers.isEmpty()) return
        CommunityUnreadsTable.upsert(
            postId = postId,
            userIds = (viewers.toSet() - fromId).toList(),
        )
    }

    sealed interface RepliesResult {
        data object Unauthorized : RepliesResult
        data object CursorInvalid : RepliesResult
        data object NotFound : RepliesResult
        data class Success(val cursor: Cursor<CommunityPostReply>) :
            RepliesResult
    }

    const val POSTS_PER_THREAD = 5
    const val PAGING_SIZE = 100

    // TODO once we get more global:
    // * hide all posts from users you don't share friends with
    //     * do that only for direct replies
    //     * repsect additional visibility table
    // * only send activity notifications within that network
    suspend fun replies(
        context: AppContext,
        fromId: UserId,
        replyTo: CommunityPostId,
        after: CommunityPostId?,
    ): Cursor<CommunityPostReply> {
        val (replies, hasNext) = suspendTransaction(context.database) {
            CommunityPostsTable.selectReplies(
                replyTo = replyTo,
                after = after,
                limit = PAGING_SIZE,
                withDeleted = true,
            )
        }
        val posts = detailsFromEntries(context, fromId, replies)
        val nextId = posts.lastOrNull()?.id?.toCursorId()
        if (posts.isEmpty()) {
            return Cursor(
                data = posts.map { post ->
                    CommunityPostReply.Single(post)
                },
                nextId = nextId.takeIf { hasNext },
            )
        }
        val threadIds = threadIds(
            context = context,
            postIds = posts.map { post -> post.id },
        )
        val threadPosts: Map<CommunityPostId, CommunityPostDetails> =
            detailsFromIds(
                context = context,
                fromId = fromId,
                ids = threadIds.flatMap { (_, threadIds) -> threadIds },
                withDeleted = true,
            ).map { details ->
                details ?: error("Cannot find all posts ($threadIds)")
            }.associateBy { details ->
                details.id
            }
        val data = posts.map { post ->
            val threadIds = threadIds[post.id].orEmpty()
            val thread = threadIds.map { id -> threadPosts.getValue(id) }
            if (
                thread.isEmpty() ||
                (posts.size > 1 && thread.size > POSTS_PER_THREAD)
            ) {
                CommunityPostReply.Single(post)
            } else {
                CommunityPostReply.Thread(listOf(post) + thread)
            }
        }
        return Cursor(
            data = data,
            nextId = nextId.takeIf { hasNext },
        )
    }

    suspend fun threadIds(
        context: AppContext,
        postIds: List<CommunityPostId>,
    ): Map<CommunityPostId, List<CommunityPostId>> {
        val limit = if (postIds.size == 1) {
            null
        } else {
            POSTS_PER_THREAD
        }
        return suspendTransaction t@{
            val repliesByPost = CommunityPostsPathTable
                .selectReplies(
                    postIds = postIds,
                    maxDepth = (limit ?: PAGING_SIZE) + 1L,
                    // todo:
                    //
                    // * pagination can break, because this limit is going
                    //   to cut mid-item.
                    // * also can break if first reply to reply contain
                    //   thousands of messages which will prevent other threads
                    //   from having threads
                    //
                    // Honestly, the behavior itself is alright, but it needs to
                    // be predictable and with worst case scenario being threads
                    // not being expanded, but nothing lost
                    limit = PAGING_SIZE * POSTS_PER_THREAD,
                )
                .groupBy { entry -> entry.replyTo }
                .mapValues { (_, replies) ->
                    replies.groupBy { reply -> reply.postDepth }
                }
            repliesByPost.mapValues { (_, repliesByDepth) ->
                repliesByDepth.keys
                    .sorted()
                    .asSequence()
                    .takeWhile { depth ->
                        repliesByDepth.getValue(depth).size == 1
                    }
                    .let { thread ->
                        if (limit != null) {
                            thread.take(limit + 1)
                        } else {
                            thread
                        }
                    }
                    .map { depth ->
                        repliesByDepth.getValue(depth).single().postId
                    }
                    .toList()
            }
        }
    }

    suspend fun replies(
        context: AppContext,
        authorization: Authorization,
        replyTo: CommunityPostDescriptor,
        cursorId: CursorId?,
    ): RepliesResult {
        AuthService
            .authorize(context, authorization, Read)
            .onFailure { return Unauthorized }
        val after = cursorId?.toCommunityPostId { return CursorInvalid }
        val noPost = suspendTransaction(context.database) {
            !CommunityPostsTable.exists(replyTo, withDeleted = true)
        }
        if (noPost) return NotFound
        val cursor = replies(
            context = context,
            fromId = authorization.id,
            replyTo = replyTo.id,
            after = after,
        )
        return RepliesResult.Success(cursor)
    }

    suspend fun upstream(
        context: AppContext,
        fromId: UserId,
        postId: CommunityPostId,
    ): List<CommunityPostDetails> = suspendTransaction(context.database) {
        val path = CommunityPostsPathTable.selectUpstream(postId)
        val entries = CommunityPostsTable
            .selectById(path, withDeleted = true)
            .map { post -> post ?: error("entries") }
        detailsFromEntries(context, fromId, entries)
    }

    sealed interface ListResult {
        data object Unauthorized : ListResult
        data object CursorInvalid : ListResult
        data class Success(val cursor: Cursor<CommunityPostDetails.Plain>) :
            ListResult
    }

    suspend fun list(
        context: AppContext,
        authorization: Authorization,
        cursorId: CursorId?,
    ): ListResult {
        val before = cursorId?.toCommunityPostId { return CursorInvalid }
        AuthService
            .authorize(context, authorization, Read)
            .onFailure { return Unauthorized }
        val friends = FriendsService.listIds(context, authorization.id)
        val targetIds = friends + authorization.id
        val (entries, hasNext) = suspendTransaction(context.database) {
            CommunityPostsTable.selectFrom(
                userId = authorization.id,
                targetIds = targetIds,
                before = before,
                limit = 100,
                withDeleted = false,
                withPrivate = false,
            )
        }
        val posts = detailsFromEntries(context, authorization.id, entries)
            .map { post -> post as Plain }
        val nextId = posts.lastOrNull()?.id?.toCursorId()
        val cursor = Cursor(
            data = posts,
            nextId = nextId.takeIf { hasNext },
        )
        return ListResult.Success(cursor)
    }

    sealed interface FromResult {
        data object Unauthorized : FromResult
        data object NotFound : FromResult
        data object CursorInvalid : FromResult
        data class Success(val cursor: Cursor<CommunityPostDetails>) :
            FromResult
    }

    suspend fun from(
        context: AppContext,
        authorization: Authorization,
        userDescriptor: UserDescriptor,
        cursorId: CursorId?,
    ): FromResult {
        val before = cursorId?.toCommunityPostId { return CursorInvalid }
        AuthService
            .authorize(context, authorization, Read)
            .onFailure { return Unauthorized }
        val user = UsersService.details(
            context = context,
            fromId = authorization.id,
            descriptor = userDescriptor,
        ) ?: return NotFound
        val selfPosts = authorization.id == userDescriptor.id
        if (!selfPosts) {
            val friends = FriendsService
                .areFriends(
                    context = context,
                    fromId = authorization.id,
                    ids = listOf(user.id),
                )
                .getValue(user.id)
            if (!friends) {
                return NotFound
            }
        }
        val (entries, hasNext) = suspendTransaction(context.database) {
            CommunityPostsTable.selectFrom(
                userId = authorization.id,
                targetIds = listOf(user.id),
                before = before,
                limit = 100,
                withDeleted = false,
                withPrivate = false,
            )
        }
        val posts = detailsFromEntries(
            context = context,
            fromId = authorization.id,
            entries = entries,
        )
        val nextId = posts.lastOrNull()?.id?.toCursorId()
        val cursor = Cursor(
            data = posts,
            nextId = nextId.takeIf { hasNext },
        )
        return FromResult.Success(cursor)
    }

    sealed interface DeleteResult {
        data object Unauthorized : DeleteResult
        data object NotFound : DeleteResult
        data object Success : DeleteResult
    }

    suspend fun delete(
        context: AppContext,
        authorization: Authorization,
        id: CommunityPostId,
    ): DeleteResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return Unauthorized }

        suspend fun transaction(): DeleteResult {
            val post = CommunityPostsTable.selectById(
                ids = listOf(id),
                withDeleted = false,
            ).first() ?: return NotFound
            if ((post as Plain).ownerId != authorization.id) {
                return NotFound
            }
            val entities = CommunityPostEntitiesTable
                .selectByPostIds(ids = listOf(id))
                .map { (_, entity) -> entity }
            val mentionedIds = entities
                .filterIsInstance<RichEntry.Mention>()
                .map { mention -> mention.userId }
                .toSet()
            val (replies) = CommunityPostsTable.selectReplies(
                replyTo = post.id,
                after = null,
                limit = 1,
                withDeleted = true,
            )
            val upstream = CommunityPostsPathTable.selectUpstream(postId = id)
            CommunityPostVisibilityTable.decrement(
                postId = upstream.firstOrNull() ?: id,
                userIds = mentionedIds,
            )
            CommunityPostVisibilityTable.deleteZeros(
                postId = upstream.firstOrNull() ?: id,
                userIds = mentionedIds,
            )
            CommunityPostEntitiesTable.deleteByPostId(id)
            val nullify = replies.isEmpty()
            if (nullify) {
                CommunityPostsTable.delete(id)
                CommunityPostsPathTable.deletePostsById(id)
                CommunityUnreadsTable.delete(id)
            } else {
                CommunityPostsTable.updateToDeleted(id)
            }
            ActivityService.onPostDeleted(
                context = context,
                id = id,
                upstream = upstream,
                nullified = nullify,
            )
            return Success
        }

        return suspendTransaction(context.database) {
            transaction()
        }
    }

    sealed interface EditResult {
        data object Unauthorized : EditResult
        data object NotFound : EditResult
        data class Ok(val details: CommunityPostDetails.Plain) : EditResult
    }

    suspend fun edit(
        context: AppContext,
        authorization: Authorization,
        id: CommunityPostId,
        rich: Field<CommunityPostRichPayload>?,
    ): EditResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return Unauthorized }
        val post = suspendTransaction(context.database) {
            CommunityPostsTable.selectById(
                ids = listOf(id),
                withDeleted = false,
            ).first()
        } ?: return NotFound
        if (post.ownerId != authorization.id) {
            return NotFound
        }
        val markdown = if (rich != null) {
            Field(rich.value.markdown)
        } else {
            null
        }

        suspend fun transaction(): EditResult {
            CommunityPostsTable.update(id, authorization.id, markdown)
            if (rich != null) {
                CommunityPostEntitiesTable.deleteByPostId(id)
                CommunityPostEntitiesTable.insertBatch(
                    postId = id,
                    entities = rich.value.entities,
                )
            }
            val details = detailsFromIds(
                context = context,
                fromId = authorization.id,
                ids = listOf(id),
                withDeleted = false,
            ).first() ?: error("Details are expected after post creation")
            return EditResult.Ok(details as Plain)
        }
        return suspendTransaction(context.database) {
            transaction()
        }
    }

    sealed interface VisitResult {
        data object Unauthorized : VisitResult
        data object NotFound : VisitResult
        data object Ok : VisitResult
    }

    suspend fun read(
        context: AppContext,
        authorization: Authorization,
        id: CommunityPostId,
        accessHash: CommunityPostAccessHash,
    ): VisitResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return Unauthorized }
        return suspendTransaction(context.database) t@{
            val post = CommunityPostsTable.selectById(
                ids = listOf(id),
                withDeleted = true,
            ).first() ?: return@t NotFound
            if (post.accessHash != accessHash) {
                return@t NotFound
            }
            val root = CommunityPostsPathTable.selectRoot(post.id)
            CommunityViewersTable.upsert(
                userId = authorization.id,
                postId = root ?: post.id,
            )
            suspend fun getMarkAsRead(): Set<CommunityPostId> {
                val result = mutableSetOf<CommunityPostId>(post.id)
                val upstream = CommunityPostsPathTable.selectUpstream(post.id)
                result += upstream
                // todo: add read method with paging prop
                //       When user paged, read() fun may be called once again
                val (replies) = CommunityPostsTable.selectReplies(
                    replyTo = post.id,
                    after = null,
                    limit = PAGING_SIZE,
                    withDeleted = true,
                )
                if (replies.isEmpty()) {
                    return result
                }
                val replyIds = replies.map { reply -> reply.id }
                result += replyIds
                val threadIds = threadIds(
                    context = context,
                    postIds = replyIds,
                )
                result += threadIds.flatMap { (_, thread) ->
                    if (replies.size > 1 && thread.size > POSTS_PER_THREAD) {
                        emptyList()
                    } else {
                        thread
                    }
                }
                return result
            }
            val markAsRead = getMarkAsRead().toList()
            CommunityUnreadsTable.markAsRead(
                userId = authorization.id,
                postIds = markAsRead,
            )
            ActivityService.onPostRead(
                context = context,
                fromId = authorization.id,
                ids = markAsRead,
            )
            Ok
        }
    }

    suspend fun detailsFromIds(
        context: AppContext,
        fromId: UserId,
        ids: List<CommunityPostId>,
        withDeleted: Boolean,
    ): List<CommunityPostDetails?> {
        val entries = suspendTransaction(context.database) {
            CommunityPostsTable.selectById(ids, withDeleted)
        }
        val details = detailsFromEntries(
            context = context,
            fromId = fromId,
            entries = entries.filterNotNull(),
        ).iterator()
        return entries.map { entry ->
            if (entry == null) {
                null
            } else {
                details.next()
            }
        }
    }

    // todo: hide post author if users are not within the same network
    suspend fun detailsFromEntries(
        context: AppContext,
        fromId: UserId,
        entries: List<CommunityPostsTable.Entry>,
    ): List<CommunityPostDetails> {
        val postIds = entries.map { entry -> entry.id }
        val ownerIds = entries.mapNotNull { entry ->
            when (entry) {
                is Plain -> entry.ownerId
                is Deleted -> null
            }
        }
        val replyUserIds = suspendTransaction(context.database) {
            CommunityPostsTable.selectReplierIds(postIds)
        }
        val sharedBy = suspendTransaction(context.database) {
            CommunitySharesTable.selectByPostIds(
                fromId = fromId,
                ids = postIds,
            )
        }
        val newUnreads = suspendTransaction(context.database) {
            CommunityUnreadsTable.selectTransitiveNewUnreads(
                userId = fromId,
                postIds = postIds,
            )
        }
        val userIds = ownerIds +
            replyUserIds.flatten() +
            sharedBy.values.flatten()
        val users = UsersService.detailsFromIds(
            context = context,
            fromId = fromId,
            ids = userIds.distinct(),
        )
        val entities = entitiesFromPostIds(context, fromId, postIds)
        val replyUserIdsIterator = replyUserIds.iterator()
        return entries.map { entry ->
            val replyUserIds = replyUserIdsIterator.next()
            entry.toPost(
                replyPreviews = replyUserIds.map { id -> users.getValue(id) },
                newUnreadId = newUnreads[entry.id],
                ownerIfPlain = { entry -> users.getValue(entry.ownerId) },
                entitiesIfPlain = { entry -> entities[entry.id].orEmpty() },
                sharedByIfPlain = { entry ->
                    val sharedBy = sharedBy[entry.id].orEmpty()
                    sharedBy.map { id -> users.getValue(id) }
                },
            )
        }
    }

    suspend fun entitiesFromPostIds(
        context: AppContext,
        fromId: UserId,
        postIds: List<CommunityPostId>,
    ): Map<CommunityPostId, RichDetails.Entities> {
        val entitiesEntries = suspendTransaction(context.database) {
            CommunityPostEntitiesTable
                .selectByPostIds(postIds)
                .groupBy(
                    keySelector = { entry -> entry.postId },
                    valueTransform = { entry -> entry.entity },
                )
        }
        val entitiesDetails = RichService.detailsFromEntries(
            context = context,
            fromId = fromId,
            entries = entitiesEntries.values.flatten(),
        ).iterator()
        val entities = entitiesEntries.mapValues { entry ->
            entry.value.associate { entity ->
                entity.id to entitiesDetails.next()
            }
        }
        return entities
    }

    inline fun CommunityPostsTable.Entry.toPost(
        replyPreviews: List<UserDetails>,
        newUnreadId: CommunityPostId?,
        ownerIfPlain: (entry: CommunityPostsTable.Entry.Plain) -> UserDetails,
        entitiesIfPlain: (
            entry: CommunityPostsTable.Entry.Plain,
        ) -> RichDetails.Entities,
        sharedByIfPlain: (
            entry: CommunityPostsTable.Entry.Plain,
        ) -> List<UserDetails>,
    ): CommunityPostDetails = when (this) {
        is Plain -> CommunityPostDetails.Plain(
            id = id,
            accessHash = accessHash,
            instant = instant,
            private = private,
            replyPreviews = replyPreviews,
            newUnreadId = newUnreadId,
            edited = edited,
            rich = RichDetails(
                markdown = markdown,
                entities = entitiesIfPlain(this),
            ),
            owner = ownerIfPlain(this),
            sharedBy = sharedByIfPlain(this),
        )

        is Deleted -> CommunityPostDetails.Deleted(
            id = id,
            accessHash = accessHash,
            instant = instant,
            private = private,
            replyPreviews = replyPreviews,
            newUnreadId = newUnreadId,
        )
    }
}
