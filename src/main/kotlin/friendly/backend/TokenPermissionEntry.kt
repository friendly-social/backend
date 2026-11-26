package friendly.backend

enum class TokenPermissionEntry {
    Write,
    Read,
    ;

    fun typed(): TokenPermission = when (this) {
        Read -> TokenPermission.Read
        Write -> TokenPermission.Write
    }
}
