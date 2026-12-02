package labs.lab10.inbound.http

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import labs.lab10.domain.MediaKind
import labs.lab10.domain.MediaService
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.UUID

private val json = Json { ignoreUnknownKeys = true }

private const val UPLOADS = "uploads/"

/**
 * Body of `POST /posts`.
 *
 * @property kind IMAGE or VIDEO.
 * @property ownerId the poster; the labs have no users, so the default is one fixed owner.
 */
@Serializable
data class CreatePostRequest(val kind: MediaKind, val ownerId: Long = 1)

/**
 * Reply of `POST /posts`.
 *
 * @property postId the PENDING post.
 * @property uploadUrl presigned PUT URL.
 * @property expiresInSeconds lifetime of the URL.
 */
@Serializable
data class CreatePostResponse(val postId: String, val uploadUrl: String, val expiresInSeconds: Long)

/**
 * Reply of `GET /posts/{id}`.
 *
 * @property id post id.
 * @property kind IMAGE or VIDEO.
 * @property status PENDING, UPLOADED, READY or FAILED.
 * @property renditions rendition name to public URL, empty until READY.
 */
@Serializable
data class PostResponse(val id: String, val kind: MediaKind, val status: String, val renditions: Map<String, String>)

/**
 * A MinIO bucket notification; only the object keys are read.
 *
 * @property records one entry per object.
 */
@Serializable
data class S3Event(@SerialName("Records") val records: List<S3Record> = emptyList()) {
    /**
     * Post ids of the objects under `uploads/`; any other key is skipped.
     */
    fun uploadedPostIds(): List<UUID> = records.mapNotNull { record ->
        val key = URLDecoder.decode(record.s3.obj.key, StandardCharsets.UTF_8)
        if (key.startsWith(UPLOADS)) runCatching { UUID.fromString(key.removePrefix(UPLOADS)) }.getOrNull() else null
    }
}

/**
 * One record of a bucket notification.
 *
 * @property s3 the object entity.
 */
@Serializable
data class S3Record(val s3: S3Entity)

/**
 * The S3 part of a record.
 *
 * @property obj the object.
 */
@Serializable
data class S3Entity(@SerialName("object") val obj: S3Object)

/**
 * An object named in a notification.
 *
 * @property key the object key.
 */
@Serializable
data class S3Object(val key: String)

/**
 * The media routes: create a post, receive the storage event, read a post.
 */
fun Route.mediaRoutes(service: MediaService, presignSeconds: Long) {
    post("/posts") {
        val request = parse<CreatePostRequest>() ?: return@post
        val created = service.createPost(request.ownerId, request.kind)
        val reply = CreatePostResponse(created.postId.toString(), created.uploadUrl.toString(), presignSeconds)
        call.respondText(json.encodeToString(reply), ContentType.Application.Json)
    }
    s3HookRoute { service.onUploaded(it) }
    get("/posts/{id}") {
        val id = call.parameters["id"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val view = id?.let { service.view(it) }
        if (view == null) {
            call.respondText("no such post", status = HttpStatusCode.NotFound)
        } else {
            val urls = view.renditions.mapValues { service.urlOf(it.value) }
            val reply = PostResponse(view.id.toString(), view.kind, view.status, urls)
            call.respondText(json.encodeToString(reply), ContentType.Application.Json)
        }
    }
}

/**
 * `POST /hooks/s3`: calls [onUploaded] for each original named in a bucket notification.
 */
fun Route.s3HookRoute(onUploaded: suspend (UUID) -> Unit) {
    post("/hooks/s3") {
        val event = parse<S3Event>() ?: return@post
        event.uploadedPostIds().forEach { onUploaded(it) }
        call.respondText("ok")
    }
}

private suspend inline fun <reified T> RoutingContext.parse(): T? = try {
    json.decodeFromString<T>(call.receiveText())
} catch (e: SerializationException) {
    call.respondText("unreadable body: ${e.message}", status = HttpStatusCode.UnprocessableEntity)
    null
}
