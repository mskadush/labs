package labs.lab10.domain

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * The kind of a post, which also picks its queue.
 *
 * @property queue name of the job queue that renders this kind.
 */
@Serializable
enum class MediaKind(val queue: String) {
    /**
     * A still image, rendered to WebP widths.
     */
    IMAGE("images"),

    /**
     * A video, rendered to an HLS ladder.
     */
    VIDEO("videos"),
}

/**
 * A job claimed by a worker.
 *
 * @property id job id.
 * @property postId the post to render.
 * @property kind what to render.
 */
data class MediaJob(val id: Long, val postId: UUID, val kind: MediaKind)

/**
 * A post as the API shows it.
 *
 * @property id post id.
 * @property kind image or video.
 * @property status PENDING, UPLOADED, READY or FAILED.
 * @property renditions rendition name to object key, as stored.
 */
data class PostView(val id: UUID, val kind: MediaKind, val status: String, val renditions: Map<String, String>)

/**
 * What the reaper did in one run.
 *
 * @property requeued jobs put back on the queue.
 * @property failed jobs that ran out of attempts.
 */
data class Reaped(val requeued: Int, val failed: Int)

/**
 * Where a job went after a failed attempt.
 */
enum class Retry {
    /**
     * The job is back on the queue.
     */
    RETRIED,

    /**

     * The job ran out of attempts.

     */
    FAILED,
}

/**
 * The outcome of rendering one job.
 */
sealed interface Processed {
    /**
     * Every rendition is uploaded.
     *
     * @property renditions rendition name to object key.
     */
    data class Ready(val renditions: Map<String, String>) : Processed

    /**
     * Rendering failed; the attempt counts against the job.
     *
     * @property reason the tail of ffmpeg's error output.
     */
    data class Rejected(val reason: String) : Processed
}

/**
 * What a storage event did to its post.
 */
enum class Uploaded {
    /**
     * The post moved to UPLOADED and a job was queued.
     */
    QUEUED,

    /**

     * The post is already past PENDING; a duplicate event.

     */
    DUPLICATE,

    /**

     * The post is gone; the object was deleted.

     */
    ORPHAN,
}
