package friendly.backend

import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.insert
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.update

object LoginCodesTable : Table("login_codes") {
    private val emailColumn = varchar("email", Email.MaxLength)
    private val codeColumn = integer("code")
    private val expirationColumn = timestamp("expiration")
    private val attemptsColumn = integer("attempts").default(0)
    private val permissionColumn =
        enumerationByName<TokenPermissionEntry>("permission", length = 32)

    override val primaryKey = PrimaryKey(emailColumn, permissionColumn)

    suspend fun insert(
        email: Email,
        code: LoginCode,
        permission: TokenPermission,
        expiration: LoginCodeExpiration,
    ) {
        insert { statement ->
            statement[emailColumn] = email.string
            statement[codeColumn] = code.int
            statement[permissionColumn] = permission.entry()
            statement[expirationColumn] = expiration.instant
        }
    }

    suspend fun select(email: Email, permission: TokenPermission): Entry? =
        selectAll()
            .where {
                (emailColumn eq email.string) and
                    (permissionColumn eq permission.entry())
            }
            .map { row -> row.toEntry() }
            .firstOrNull()

    suspend fun updateAttempts(
        email: Email,
        permission: TokenPermission,
        attempts: LoginCodeAttempts,
    ) {
        update(
            where = {
                (emailColumn eq email.string) and
                    (permissionColumn eq permission.entry())
            },
        ) { statement ->
            statement[attemptsColumn] = attempts.int
        }
    }

    suspend fun delete(email: Email, permission: TokenPermission) {
        deleteWhere {
            (emailColumn eq email.string) and
                (permissionColumn eq permission.entry())
        }
    }

    data class Entry(
        val email: Email,
        val code: LoginCode,
        val expiration: LoginCodeExpiration,
        val attempts: LoginCodeAttempts,
    )

    private fun ResultRow.toEntry(): Entry = Entry(
        email = Email.orThrow(this[emailColumn]),
        code = LoginCode.orThrow(this[codeColumn]),
        expiration = LoginCodeExpiration(this[expirationColumn]),
        attempts = LoginCodeAttempts.orThrow(this[attemptsColumn]),
    )
}
