package friendly.backend

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

@Serializable
@JvmInline
value class TokenPermissionSerializable(val string: String) {
    init {
        typedOr { string ->
            throw SerializationException("Unknown token permission '$string'")
        }
    }

    inline fun typedOr(block: (String) -> TokenPermission): TokenPermission =
        when (string) {
            "write" -> Write
            "read" -> Read
            else -> block(string)
        }

    fun typed(): TokenPermission = typedOr { string ->
        error("Unknown token permission '$string'")
    }
}
