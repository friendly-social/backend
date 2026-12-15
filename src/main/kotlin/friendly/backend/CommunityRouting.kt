package friendly.backend

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.Serializable

object CommunityRouting {
    fun share(context: AppContext) {
        context.routing.post("/community/{id}/{accessHash}/share") {
            val authorization = call.authorization()
            val id = call.postId("id")
            val accessHash = call.postAccessHash("accessHash")
            val post = CommunityPostDescriptor(id, accessHash)
            val result = CommunityService.share(
                context = context,
                authorization = authorization,
                post = post,
            )
            when (result) {
                is Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                is NotFound -> call.respond(HttpStatusCode.NotFound)
                is Forbidden -> call.respond(HttpStatusCode.Forbidden)
                is Ok -> call.respond(HttpStatusCode.OK)
            }
        }
    }

    fun unshare(context: AppContext) {
        context.routing.post("/community/{id}/{accessHash}/unshare") {
            val authorization = call.authorization()
            val id = call.postId("id")
            val accessHash = call.postAccessHash("accessHash")
            val post = CommunityPostDescriptor(id, accessHash)
            val result = CommunityService.unshare(
                context = context,
                authorization = authorization,
                post = post,
            )
            when (result) {
                is Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                is NotFound -> call.respond(HttpStatusCode.NotFound)
                is Ok -> call.respond(HttpStatusCode.OK)
            }
        }
    }

    @Serializable
    data class Details2Response(
        val post: CommunityPostDetailsSerializable,
        val replies: CursorSerializable<CommunityPostReplySerializable>,
        val upstream: List<CommunityPostDetailsSerializable>,
    )

    fun details2(context: AppContext) {
        context.routing.get("/community/2/{id}/{accessHash}") {
            val authorization = call.authorization()
            val id = call.postId("id")
            val accessHash = call.postAccessHash("accessHash")
            val descriptor = CommunityPostDescriptor(id, accessHash)
            val result = CommunityService.details(
                context = context,
                authorization = authorization,
                descriptor = descriptor,
            )
            when (result) {
                is Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                is NotFound -> call.respond(HttpStatusCode.NotFound)
                is Success -> call.respond(result.serializable2())
            }
        }
    }

    @Suppress("ktlint:standard:max-line-length")
    fun CommunityService.DetailsResult.Success.serializable2(): Details2Response =
        Details2Response(
            post = post.serializable(),
            replies = replies.serializable { post -> post.serializable() },
            upstream = upstream.map { post -> post.serializable() },
        )

    @Serializable
    data class DetailsResponse(
        val post: CommunityPostDetailsSerializable,
        val replies: CursorSerializable<CommunityPostDetailsSerializable>,
        val upstream: List<CommunityPostDetailsSerializable>,
    )

    fun details(context: AppContext) {
        context.routing.get("/community/{id}/{accessHash}") {
            val authorization = call.authorization()
            val id = call.postId("id")
            val accessHash = call.postAccessHash("accessHash")
            val descriptor = CommunityPostDescriptor(id, accessHash)
            val result = CommunityService.details(
                context = context,
                authorization = authorization,
                descriptor = descriptor,
            )
            when (result) {
                is Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                is NotFound -> call.respond(HttpStatusCode.NotFound)
                is Success -> call.respond(result.serializable())
            }
        }
    }

    fun CommunityService.DetailsResult.Success.serializable(): DetailsResponse =
        DetailsResponse(
            post = post.serializable(),
            replies = replies.serializable { reply ->
                when (reply) {
                    is CommunityPostReply.Single -> reply.post
                    is CommunityPostReply.Thread -> reply.thread.first()
                }.serializable()
            },
            upstream = upstream.map { post -> post.serializable() },
        )

    fun post(context: AppContext) {
        context.routing.post("/community") {
            val authorization = call.authorization()
            val payload = call.receive<CommunityPostPayloadSerializable>()
            val result = CommunityService.post(
                context = context,
                authorization = authorization,
                payload = payload.typed(),
            )
            when (result) {
                is Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                is NotFound -> call.respond(HttpStatusCode.NotFound)
                is EntityNotAllowed -> call.respond(
                    status = HttpStatusCode.Conflict,
                    message = result.notAllowed.serializable(),
                )
                is Success -> call.respond(result.details.serializable())
            }
        }
    }

    fun list(context: AppContext) {
        context.routing.get("/community/list/{cursorId?}") {
            val authorization = call.authorization()
            val cursorId = call.cursorIdOrNull("cursorId")
            val result = CommunityService.list(
                context = context,
                authorization = authorization,
                cursorId = cursorId,
            )
            when (result) {
                is Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                is CursorInvalid -> call.respond(HttpStatusCode.BadRequest)
                is Success -> {
                    val response = result.cursor
                        .serializable { post -> post.serializable() }
                    call.respond(response)
                }
            }
        }
    }

    fun from(context: AppContext) {
        context.routing.get(
            "/community/from/{userId}/{userAccessHash}/{cursorId?}",
        ) {
            val authorization = call.authorization()
            val userId = call.userId("userId")
            val userAccessHash = call.userAccessHash("userAccessHash")
            val userDescriptor = UserDescriptor(userId, userAccessHash)
            val cursorId = call.cursorIdOrNull("cursorId")
            val result = CommunityService.from(
                context = context,
                authorization = authorization,
                userDescriptor = userDescriptor,
                cursorId = cursorId,
            )
            when (result) {
                is Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                is NotFound -> call.respond(HttpStatusCode.NotFound)
                is CursorInvalid -> call.respond(HttpStatusCode.BadRequest)
                is Success -> {
                    val response = result.cursor
                        .serializable { post -> post.serializable() }
                    call.respond(response)
                }
            }
        }
    }

    fun replies2(context: AppContext) {
        context.routing.get(
            "/community/{id}/{accessHash}/replies2/{cursorId?}",
        ) {
            val authorization = call.authorization()
            val id = call.postId("id")
            val accessHash = call.postAccessHash("accessHash")
            val cursorId = call.cursorIdOrNull("cursorId")
            val result = CommunityService.replies(
                context = context,
                authorization = authorization,
                replyTo = CommunityPostDescriptor(id, accessHash),
                cursorId = cursorId,
            )
            when (result) {
                is Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                is NotFound -> call.respond(HttpStatusCode.NotFound)
                is CursorInvalid -> call.respond(HttpStatusCode.BadRequest)
                is Success -> {
                    val response = result.cursor
                        .serializable { post -> post.serializable() }
                    call.respond(response)
                }
            }
        }
    }

    fun replies(context: AppContext) {
        context.routing.get(
            "/community/{id}/{accessHash}/replies/{cursorId?}",
        ) {
            val authorization = call.authorization()
            val id = call.postId("id")
            val accessHash = call.postAccessHash("accessHash")
            val cursorId = call.cursorIdOrNull("cursorId")
            val result = CommunityService.replies(
                context = context,
                authorization = authorization,
                replyTo = CommunityPostDescriptor(id, accessHash),
                cursorId = cursorId,
            )
            when (result) {
                is Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                is NotFound -> call.respond(HttpStatusCode.NotFound)
                is CursorInvalid -> call.respond(HttpStatusCode.BadRequest)
                is Success -> {
                    val response = result.cursor.serializable { reply ->
                        when (reply) {
                            is CommunityPostReply.Single ->
                                reply.post
                            is CommunityPostReply.Thread ->
                                reply.thread.first()
                        }.serializable()
                    }
                    call.respond(response)
                }
            }
        }
    }

    @Serializable
    data class EditBody(
        val rich: FieldSerializable<CommunityPostRichPayloadSerializable>?,
    )

    fun edit(context: AppContext) {
        context.routing.post("/community/{id}/edit") {
            val authorization = call.authorization()
            val id = call.postId("id")
            val body = call.receive<EditBody>()
            val result = CommunityService.edit(
                context = context,
                authorization = authorization,
                id = id,
                rich = body.rich?.typed { value -> value.typed() },
            )
            when (result) {
                is Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                is NotFound -> call.respond(HttpStatusCode.NotFound)
                is Ok -> call.respond(
                    status = HttpStatusCode.OK,
                    message = result.details.serializable(),
                )
            }
        }
    }

    fun delete(context: AppContext) {
        context.routing.post("/community/{id}/delete") {
            val authorization = call.authorization()
            val id = call.postId("id")
            val result = CommunityService.delete(
                context = context,
                authorization = authorization,
                id = id,
            )
            when (result) {
                Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                NotFound -> call.respond(HttpStatusCode.NotFound)
                Success -> call.respond(HttpStatusCode.OK)
            }
        }
    }

    fun read(context: AppContext) {
        context.routing.post("/community/{id}/{accessHash}/read") {
            val authorization = call.authorization()
            val id = call.postId("id")
            val accessHash = call.postAccessHash("accessHash")
            val result = CommunityService.read(
                context = context,
                authorization = authorization,
                id = id,
                accessHash = accessHash,
            )
            when (result) {
                Unauthorized -> call.respond(HttpStatusCode.Unauthorized)
                NotFound -> call.respond(HttpStatusCode.NotFound)
                Ok -> call.respond(HttpStatusCode.OK)
            }
        }
    }
}
