package friendly.backend

import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction

object AuthService {
    sealed interface AuthorizeResult {
        data object Failure : AuthorizeResult
        data object Success : AuthorizeResult
    }

    suspend fun authorize(
        context: AppContext,
        authorization: Authorization,
        permission: TokenPermission,
    ): AuthorizeResult {
        val token = authorization.token
        val userId = authorization.id
        return suspendTransaction(context.database) t@{
            val tokenEntry = TokensTable.select(token, userId)
                ?: return@t Failure
            if (permission in tokenEntry.permission) {
                UsersTable.refreshOnline(userId, context.clock.now())
                AuthorizeResult.Success
            } else {
                AuthorizeResult.Failure
            }
        }
    }

    sealed interface EmailResult {
        data object UnknownEmail : EmailResult
        data object Success : EmailResult
    }

    suspend fun email(
        context: AppContext,
        email: Email,
        permission: TokenPermission,
        localeCode: LocaleCode,
    ): EmailResult {
        return suspendTransaction(context.database) {
            val ownerId = EmailsTable.select(email)
            if (ownerId == null) {
                return@suspendTransaction UnknownEmail
            }
            val previousEntry = LoginCodesTable.select(email, permission)
            if (previousEntry != null) {
                val now = context.clock.now()
                val isCodeActive = now < previousEntry.expiration.instant
                if (isCodeActive) {
                    return@suspendTransaction Success
                }
                LoginCodesTable.delete(email, permission)
            }
            val now = context.clock.now()
            val loginCode = LoginCode.random(context.random)
            val expiration = LoginCodeExpiration.createdNow(now)
            LoginCodesTable.insert(email, loginCode, permission, expiration)
            AuthMailService.send(
                context = context,
                email = email,
                localeCode = localeCode,
                loginCode = loginCode,
                permission = permission,
            )
            Success
        }
    }

    sealed interface LoginResult {
        data object InvalidCode : LoginResult
        data class Success(
            val token: Token,
            val id: UserId,
            val accessHash: UserAccessHash,
        ) : LoginResult
    }

    suspend fun login(
        context: AppContext,
        email: Email,
        permission: TokenPermission,
        code: LoginCode,
    ): LoginResult {
        return suspendTransaction(context.database) t@{
            val ownerId = EmailsTable.select(email)
                ?: return@t LoginResult.InvalidCode
            val entry = LoginCodesTable.select(email, permission)
                ?: return@t LoginResult.InvalidCode
            val now = context.clock.now()
            if (now > entry.expiration.instant) {
                return@t LoginResult.InvalidCode
            }
            if (entry.attempts.int == LoginCodeAttempts.Max) {
                return@t LoginResult.InvalidCode
            }
            if (entry.code != code) {
                LoginCodesTable.updateAttempts(
                    email = email,
                    permission = permission,
                    attempts = entry.attempts.incrementOrThrow(),
                )
                return@t LoginResult.InvalidCode
            }
            LoginCodesTable.delete(email, permission)
            val token = TokensService.add(context, ownerId, permission)
            val ids = listOf(ownerId)
            val details = UsersService.detailsLegacy(
                context,
                ownerId,
                ids,
            ).first()
            checkNotNull(details) {
                "User must exist if userId was found in emails"
            }
            LoginResult.Success(token, ownerId, details.accessHash)
        }
    }
}

inline fun AuthService.AuthorizeResult.onFailure(
    block: () -> Unit,
): AuthService.AuthorizeResult {
    if (this is AuthService.AuthorizeResult.Failure) block()
    return this
}
