package friendly.backend

data class RichEntityId(val long: Long) {
    fun serializable(): RichEntityIdSerializable =
        RichEntityIdSerializable(long)
}
