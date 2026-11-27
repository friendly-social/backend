package friendly.backend

import kotlinx.serialization.Serializable

@Serializable
@JvmInline
value class RichEntityIdSerializable(val long: Long) {
    fun typed(): RichEntityId = RichEntityId(long)
}
