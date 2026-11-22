package friendly.backend.Sharing

import friendly.backend.CommunityPostId
import friendly.backend.UserId

data class SharingPayload(
    val postId: CommunityPostId,
    val postAuthorId: UserId,
    val sharedUserId: UserId,
)
