package friendly.backend

sealed interface TokenPermission {
    fun serializable(): TokenPermissionSerializable
    fun entry(): TokenPermissionEntry

    data object Write : TokenPermission {
        override fun serializable(): TokenPermissionSerializable =
            TokenPermissionSerializable(string = "write")
        override fun entry(): TokenPermissionEntry = TokenPermissionEntry.Write
    }

    data object Read : TokenPermission {
        override fun serializable(): TokenPermissionSerializable =
            TokenPermissionSerializable(string = "read")
        override fun entry(): TokenPermissionEntry = TokenPermissionEntry.Read
    }

    private val rank get() = when (this) {
        is Read -> 0
        is Write -> 1
    }

    /**
     * For future extensibility:
     *
     * * Checks if current permission IS or INCLUDES [other] permission
     */
    operator fun contains(other: TokenPermission): Boolean = when (this) {
        is Read -> other is Read
        is Write -> true
    }
}
