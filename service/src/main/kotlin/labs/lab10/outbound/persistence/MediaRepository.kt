package labs.lab10.outbound.persistence

import kotlinx.serialization.json.Json
import labs.lab10.config.JobConfig
import labs.lab10.domain.MediaJob
import labs.lab10.domain.MediaKind
import labs.lab10.domain.PostView
import labs.lab10.domain.Reaped
import labs.lab10.domain.Retry
import labs.outbound.persistence.Database
import java.sql.Timestamp
import java.time.Clock
import java.time.Duration
import java.util.UUID

/**
 * Posts and the Postgres job queue, in plain JDBC.
 *
 * Claim, retry and reap are single statements, so no worker holds a lock between calls.
 *
 * @property database the pool.
 * @property clock the clock behind `created_at` and the cleanup cutoff.
 * @property jobs attempt and timeout limits.
 */
class MediaRepository(private val database: Database, private val clock: Clock, private val jobs: JobConfig) {
    /**
     * Inserts a PENDING post.
     */
    suspend fun createPost(id: UUID, ownerId: Long, kind: MediaKind) = database.query { connection ->
        connection.prepareStatement(INSERT_POST).use { statement ->
            statement.setObject(1, id)
            statement.setLong(2, ownerId)
            statement.setString(KIND_PARAM, kind.name)
            statement.setTimestamp(CREATED_PARAM, Timestamp.from(clock.instant()))
            statement.executeUpdate()
        }
    }

    /**
     * Moves a PENDING post to UPLOADED and queues its job, atomically; returns the job id, or null if none moved.
     */
    suspend fun markUploaded(postId: UUID): Long? = database.query { connection ->
        connection.prepareStatement(MARK_UPLOADED).use { statement ->
            statement.setObject(1, postId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else null }
        }
    }

    /**
     * True if the post row still exists.
     */
    suspend fun exists(postId: UUID): Boolean = database.query { connection ->
        connection.prepareStatement("SELECT 1 FROM posts WHERE id = ?").use { statement ->
            statement.setObject(1, postId)
            statement.executeQuery().use { rows -> rows.next() }
        }
    }

    /**
     * Reads a post with its stored renditions.
     */
    suspend fun findPost(postId: UUID): PostView? = database.query { connection ->
        connection.prepareStatement("SELECT kind, status, renditions FROM posts WHERE id = ?").use { statement ->
            statement.setObject(1, postId)
            statement.executeQuery().use { rows ->
                if (!rows.next()) return@use null
                val stored = rows.getString("renditions")
                PostView(
                    postId,
                    MediaKind.valueOf(rows.getString("kind")),
                    rows.getString("status"),
                    stored?.let { Json.decodeFromString<Map<String, String>>(it) }.orEmpty(),
                )
            }
        }
    }

    /**
     * Takes the oldest QUEUED job of a queue; `SKIP LOCKED` lets workers take different rows without blocking.
     */
    suspend fun claim(kind: MediaKind): MediaJob? = database.query { connection ->
        connection.prepareStatement(CLAIM).use { statement ->
            statement.setString(1, kind.queue)
            statement.executeQuery().use { rows ->
                if (!rows.next()) return@use null
                MediaJob(rows.getLong("id"), rows.getObject("post_id", UUID::class.java), kind)
            }
        }
    }

    /**
     * Marks a job DONE and its post READY; returns seconds from queueing to ready.
     */
    suspend fun complete(jobId: Long, renditionsJson: String): Double = database.query { connection ->
        connection.prepareStatement(COMPLETE).use { statement ->
            statement.setLong(1, jobId)
            statement.setString(2, renditionsJson)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getDouble(1) else 0.0 }
        }
    }

    /**
     * Requeues a job after a failed attempt, or fails it and its post once attempts are spent.
     */
    suspend fun retryOrFail(jobId: Long): Retry = database.query { connection ->
        connection.prepareStatement(RETRY_OR_FAIL).use { statement ->
            statement.setInt(1, jobs.maxAttempts)
            statement.setLong(2, jobId)
            statement.executeQuery().use { rows ->
                if (rows.next() && rows.getString(1) == FAILED) Retry.FAILED else Retry.RETRIED
            }
        }
    }

    /**
     * Returns abandoned RUNNING jobs to QUEUED, or fails them once attempts are spent.
     */
    suspend fun reap(): Reaped = database.query { connection ->
        connection.prepareStatement(REAP).use { statement ->
            statement.setInt(1, jobs.maxAttempts)
            statement.setDouble(2, jobs.lockTimeoutSeconds.toDouble())
            statement.executeQuery().use { rows ->
                rows.next()
                Reaped(rows.getInt("requeued"), rows.getInt("failed"))
            }
        }
    }

    /**
     * Counts QUEUED jobs per queue.
     */
    suspend fun queueDepth(): Map<String, Long> = database.query { connection ->
        connection.createStatement().use { statement ->
            statement.executeQuery(QUEUE_DEPTH).use { rows ->
                buildMap { while (rows.next()) put(rows.getString(1), rows.getLong(2)) }
            }
        }
    }

    /**
     * Deletes PENDING posts older than the TTL by the injected clock; returns their ids.
     */
    suspend fun purgePending(): List<UUID> = database.query { connection ->
        val cutoff = clock.instant().minus(Duration.ofHours(jobs.pendingTtlHours))
        connection.prepareStatement(PURGE_PENDING).use { statement ->
            statement.setTimestamp(1, Timestamp.from(cutoff))
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(rows.getObject(1, UUID::class.java)) }
            }
        }
    }

    /**
     * The SQL, kept as named statements.
     */
    private companion object {
        const val FAILED = "FAILED"
        const val KIND_PARAM = 3
        const val CREATED_PARAM = 4

        const val INSERT_POST =
            "INSERT INTO posts (id, owner_id, kind, status, created_at) VALUES (?, ?, ?, 'PENDING', ?)"
        const val QUEUE_DEPTH = "SELECT queue, count(*) FROM media_jobs WHERE status = 'QUEUED' GROUP BY queue"
        const val PURGE_PENDING = "DELETE FROM posts WHERE status = 'PENDING' AND created_at < ? RETURNING id"

        val MARK_UPLOADED = """
            WITH up AS (
              UPDATE posts SET status = 'UPLOADED' WHERE id = ? AND status = 'PENDING' RETURNING id, kind
            )
            INSERT INTO media_jobs (post_id, queue)
            SELECT id, CASE kind WHEN 'IMAGE' THEN 'images' ELSE 'videos' END FROM up
            RETURNING id
        """.trimIndent()

        val CLAIM = """
            UPDATE media_jobs SET status = 'RUNNING', locked_at = now(), attempts = attempts + 1
            WHERE id = (SELECT id FROM media_jobs WHERE queue = ? AND status = 'QUEUED'
                        ORDER BY id FOR UPDATE SKIP LOCKED LIMIT 1)
            RETURNING id, post_id
        """.trimIndent()

        val COMPLETE = """
            WITH j AS (
              UPDATE media_jobs SET status = 'DONE', locked_at = NULL WHERE id = ?
              RETURNING post_id, extract(epoch FROM now() - created_at) AS secs
            ), p AS (
              UPDATE posts SET status = 'READY', renditions = ?::jsonb WHERE id IN (SELECT post_id FROM j)
            )
            SELECT secs FROM j
        """.trimIndent()

        val RETRY_OR_FAIL = """
            WITH j AS (
              UPDATE media_jobs SET status = CASE WHEN attempts >= ? THEN 'FAILED' ELSE 'QUEUED' END, locked_at = NULL
              WHERE id = ? RETURNING post_id, status
            ), p AS (
              UPDATE posts SET status = 'FAILED' WHERE id IN (SELECT post_id FROM j WHERE status = 'FAILED')
            )
            SELECT status FROM j
        """.trimIndent()

        val REAP = """
            WITH reaped AS (
              UPDATE media_jobs SET status = CASE WHEN attempts >= ? THEN 'FAILED' ELSE 'QUEUED' END, locked_at = NULL
              WHERE status = 'RUNNING' AND locked_at < now() - make_interval(secs => ?)
              RETURNING post_id, status
            ), p AS (
              UPDATE posts SET status = 'FAILED' WHERE id IN (SELECT post_id FROM reaped WHERE status = 'FAILED')
            )
            SELECT count(*) FILTER (WHERE status = 'QUEUED') AS requeued,
                   count(*) FILTER (WHERE status = 'FAILED') AS failed
            FROM reaped
        """.trimIndent()
    }
}
