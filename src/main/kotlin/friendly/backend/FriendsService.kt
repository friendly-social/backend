package friendly.backend

import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

object FriendsService {

    sealed interface GenerateResult {
        data object Unauthorized : GenerateResult
        data class Success(val token: FriendToken, val expiration: Instant) :
            GenerateResult
    }

    suspend fun generate(
        context: AppContext,
        authorization: Authorization,
    ): GenerateResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return GenerateResult.Unauthorized }
        return suspendTransaction(context.database) {
            val previousEntry = FriendTokensTable.select(authorization.id)
            val now = context.clock.now()
            if (
                previousEntry != null &&
                previousEntry.expiration - now > 1.hours
            ) {
                GenerateResult.Success(
                    token = previousEntry.token,
                    expiration = previousEntry.expiration,
                )
            } else {
                generateForce(context, authorization.id)
            }
        }
    }

    suspend fun generateForce(
        context: AppContext,
        authorization: Authorization,
    ): GenerateResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return GenerateResult.Unauthorized }
        return suspendTransaction(context.database) {
            generateForce(context, authorization.id)
        }
    }

    suspend fun generateForce(
        context: AppContext,
        userId: UserId,
    ): GenerateResult.Success = suspendTransaction(context.database) {
        FriendTokensTable.delete(userId)
        val token = FriendToken.random(context.random)
        val expiration = context.clock.now() + 1.days
        FriendTokensTable.insert(userId, token, expiration)
        GenerateResult.Success(token, expiration)
    }

    sealed interface AddResult {
        data object Unauthorized : AddResult
        data object FriendTokenExpired : AddResult
        data object Success : AddResult
    }

    suspend fun add(
        context: AppContext,
        authorization: Authorization,
        token: FriendToken,
    ): AddResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return AddResult.Unauthorized }
        if (addViaPermanentLink(context, authorization, token)) {
            return Success
        }
        return suspendTransaction(context.database) t@{
            val entry = FriendTokensTable.select(token)
                ?: return@t AddResult.FriendTokenExpired
            val isTokenValid = context.clock.now() < entry.expiration
            if (!isTokenValid) {
                return@t FriendTokenExpired
            }
            if (entry.ownerId == authorization.id) {
                return@t AddResult.Success
            }
            val outgoing = FriendsTable.select(
                descriptors = listOf(
                    FriendsTable.Descriptor(
                        fromId = authorization.id,
                        toId = entry.ownerId,
                    ),
                ),
            ).first()
            val shouldSendNotification = outgoing == null
            FriendsTable.upsert(
                fromId = authorization.id,
                toId = entry.ownerId,
                decision = Request,
                declineTimes = 0,
                declineForgetRandom = 0.milliseconds,
                instant = context.clock.now(),
            )
            FriendsTable.upsert(
                fromId = entry.ownerId,
                toId = authorization.id,
                decision = Request,
                declineTimes = 0,
                declineForgetRandom = 0.milliseconds,
                instant = context.clock.now(),
            )
            if (shouldSendNotification) {
                ActivityService.onNewRequest(
                    context = context,
                    fromId = authorization.id,
                    toId = entry.ownerId,
                    isMutual = true,
                )
            }
            Success
        }
    }

    suspend fun addViaPermanentLink(
        context: AppContext,
        authorization: Authorization,
        token: FriendToken,
    ): Boolean {
        val link = PermanentLinks.Entries
            .firstOrNull { (permanentToken) -> permanentToken == token }
            ?: return false
        val userId = link.userId
        suspendTransaction(context.database) {
            FriendsTable.upsert(
                fromId = authorization.id,
                toId = userId,
                decision = Request,
                declineTimes = 0,
                declineForgetRandom = 0.milliseconds,
                instant = context.clock.now(),
            )
            FriendsTable.upsert(
                fromId = userId,
                toId = authorization.id,
                decision = Request,
                declineTimes = 0,
                declineForgetRandom = 0.milliseconds,
                instant = context.clock.now(),
            )
        }
        return true
    }

    sealed interface AddDetailsResult {
        data object Expired : AddDetailsResult
        data class Success(
            val nickname: Nickname,
            val description: UserDescription,
            val interests: InterestList,
            val avatar: FileDescriptor?,
            val expiration: Instant,
        ) : AddDetailsResult
    }

    suspend fun addDetails(
        context: AppContext,
        token: FriendToken,
    ): AddDetailsResult {
        return suspendTransaction(context.database) t@{
            val entry = FriendTokensTable.select(token)
                ?: return@t AddDetailsResult.Expired
            val isTokenValid = context.clock.now() < entry.expiration
            if (!isTokenValid) {
                return@t AddDetailsResult.Expired
            }
            val userEntry = UsersTable
                .select(listOf(entry.ownerId))
                .getValue(entry.ownerId)
            val interests = InterestsTable
                .select(listOf(userEntry.id))
                .first()
                .list
            AddDetailsResult.Success(
                nickname = userEntry.nickname,
                description = userEntry.description,
                avatar = userEntry.avatar,
                interests = interests,
                expiration = entry.expiration,
            )
        }
    }

    sealed interface RequestResult {
        data object Unauthorized : RequestResult
        data object NotFound : RequestResult
        data object Success : RequestResult
    }

    suspend fun request(
        context: AppContext,
        authorization: Authorization,
        userId: UserId,
        userAccessHash: UserAccessHash,
    ): RequestResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return RequestResult.Unauthorized }
        if (userId == authorization.id) {
            return Success
        }
        getUser(context, authorization, userId, userAccessHash)
            ?: return RequestResult.NotFound
        val descriptor = FriendsTable.Descriptor(authorization.id, userId)
        val (outgoing, incoming) = suspendTransaction(context.database) {
            FriendsTable.select(
                descriptors = listOf(
                    descriptor,
                    descriptor.swap(),
                ),
            ).map { entry -> entry?.decision }
        }
        return suspendTransaction(context.database) {
            val shouldSendNotification = outgoing == null
            if (shouldSendNotification) {
                if (incoming != Decline) {
                    val isMutual = incoming == Request
                    val notification = NotificationPayload.NewRequest(
                        toId = userId,
                        fromId = authorization.id,
                        isMutual = isMutual,
                    )
                    ActivityService.onNewRequest(
                        context = context,
                        fromId = authorization.id,
                        toId = userId,
                        isMutual = isMutual,
                    )
                    val scheduled = NotificationsService
                        .schedule(context, listOf(notification))
                    NotificationsService.executeEach(context, scheduled)
                }
            }
            FriendsTable.upsert(
                fromId = authorization.id,
                toId = userId,
                decision = Request,
                declineTimes = 0,
                declineForgetRandom = 0.milliseconds,
                instant = context.clock.now(),
            )
            RequestResult.Success
        }
    }

    sealed interface DeclineResult {
        data object Unauthorized : DeclineResult
        data object NotFound : DeclineResult
        data object Success : DeclineResult
    }

    suspend fun decline(
        context: AppContext,
        authorization: Authorization,
        userId: UserId,
        userAccessHash: UserAccessHash,
    ): DeclineResult {
        AuthService
            .authorize(context, authorization, Write)
            .onFailure { return DeclineResult.Unauthorized }
        if (userId == authorization.id) {
            return Success
        }
        getUser(context, authorization, userId, userAccessHash)
            ?: return DeclineResult.NotFound
        val declineForgetRandom = (0..30).random(context.random).days
        return suspendTransaction(context.database) {
            val declineTimes = FriendsTable.select(
                listOf(
                    FriendsTable.Descriptor(
                        fromId = authorization.id,
                        toId = userId,
                    ),
                ),
            ).first()?.declineTimes ?: 0
            FriendsTable.upsert(
                fromId = authorization.id,
                toId = userId,
                decision = Decline,
                declineTimes = declineTimes + 1,
                declineForgetRandom = declineForgetRandom,
                instant = context.clock.now(),
            )
            ActivityService.onNewDecline(
                context = context,
                fromId = authorization.id,
                toId = userId,
            )
            DeclineResult.Success
        }
    }

    private suspend fun getUser(
        context: AppContext,
        authorization: Authorization,
        id: UserId,
        accessHash: UserAccessHash,
    ): UserDetails? {
        val user = UsersService
            .detailsFromIds(context, authorization.id, listOf(id))
            .values.singleOrNull()
            ?: return null
        if (accessHash != user.accessHash) {
            return null
        }
        return user
    }

    suspend fun commonFriendIds(
        context: AppContext,
        firstUserId: UserId,
        secondUserId: UserId,
    ): List<UserId> {
        val firstFriends = listIds(context, fromId = firstUserId)
        val secondFriends = listIds(context, fromId = secondUserId)
        return firstFriends.intersect(secondFriends).toList()
    }

    suspend fun list(context: AppContext, fromId: UserId): List<UserDetails> {
        val friendIds = listIds(context, fromId)
        val friendDetails = UsersService.detailsLegacy(
            context = context,
            fromId = fromId,
            ids = friendIds,
        ).map { details ->
            details ?: error(
                "User not found, but it is unexpected since all friend ids must be existing users",
            )
        }
        return friendDetails
    }

    suspend fun listIds(context: AppContext, fromId: UserId): List<UserId> =
        suspendTransaction(context.database) {
            val outgoingEntries = FriendsTable
                .selectOutgoing(listOf(fromId))
                .filter { entry -> entry.decision == Request }
            val incomingEntries = FriendsTable.select(
                descriptors = outgoingEntries.map { entry ->
                    entry.descriptor.swap()
                },
            )
            val mutualFriends = outgoingEntries.zip(incomingEntries)
                .filter { (_, incoming) ->
                    incoming?.decision == Request
                }
                .sortedByDescending { (outgoing, incoming) ->
                    maxOf(outgoing.id.long, incoming!!.id.long)
                }
                .map { (outgoing) -> outgoing.toId }
            mutualFriends
        }

    suspend fun areFriends(
        context: AppContext,
        fromId: UserId,
        ids: List<UserId>,
    ): Map<UserId, Boolean> = suspendTransaction(context.database) {
        val allIds = listOf(fromId) + ids
        val entries = FriendsTable.select(
            fromIds = allIds,
            toIds = allIds,
        )
        val outgoingEntries = entries
            .filter { entry -> entry.fromId == fromId }
            .associateBy { entry -> entry.toId }
        val incomingEntries = entries
            .filter { entry -> entry.toId == fromId }
            .associateBy { entry -> entry.fromId }
        ids.associate { id ->
            val outgoingRequest = outgoingEntries[id]?.decision == Request
            val incomingRequest = incomingEntries[id]?.decision == Request
            val friends = outgoingRequest && incomingRequest
            id to friends
        }
    }
}
