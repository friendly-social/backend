package friendly.backend

data class CommunitySharingEntry(
    val postId: CommunityPostId,
    val postAuthorId: UserId,
    val sharedUserId: UserId,
)
