package labs.lab10.domain

import labs.lab10.outbound.persistence.MediaRepository
import labs.lab10.outbound.s3.MediaStore
import java.net.URL
import java.util.UUID

/**
 * A new post and where to upload its original.
 *
 * @property postId the PENDING post.
 * @property uploadUrl presigned PUT for `uploads/{postId}`.
 */
data class CreatedPost(val postId: UUID, val uploadUrl: URL)

/**
 * Creating posts, confirming uploads from storage events, and reading posts back.
 *
 * @property repository posts and the job queue.
 * @property store the bucket.
 * @property newId mints post ids.
 */
class MediaService(
    private val repository: MediaRepository,
    private val store: MediaStore,
    private val newId: () -> UUID = UUID::randomUUID,
) {
    /**
     * Creates a PENDING post and signs its upload URL.
     */
    suspend fun createPost(ownerId: Long, kind: MediaKind): CreatedPost {
        val id = newId()
        repository.createPost(id, ownerId, kind)
        return CreatedPost(id, store.presignPut("uploads/$id"))
    }

    /**
     * Confirms an upload from the storage event, never from the client.
     *
     * A missing post means cleanup ran first, so the object is an orphan and is deleted.
     * A post past PENDING is a redelivered event and is left alone.
     */
    suspend fun onUploaded(postId: UUID): Uploaded {
        if (repository.markUploaded(postId) != null) return Uploaded.QUEUED
        if (repository.exists(postId)) return Uploaded.DUPLICATE
        store.delete("uploads/$postId")
        return Uploaded.ORPHAN
    }

    /**
     * Deletes the original of a post the cleanup removed.
     */
    suspend fun dropOriginal(postId: UUID) {
        store.delete("uploads/$postId")
    }

    /**
     * Reads a post.
     */
    suspend fun view(postId: UUID): PostView? = repository.findPost(postId)

    /**
     * The public URL of a stored rendition key.
     */
    fun urlOf(key: String): String = store.publicUrl(key)
}
