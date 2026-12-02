package labs.lab10.config

import io.ktor.server.config.ApplicationConfig

/**
 * The `media` section of `application.conf`.
 *
 * @property s3 object storage settings.
 * @property worker ffmpeg and worker pool settings.
 * @property jobs queue, reaper and cleanup settings.
 */
data class MediaConfig(val s3: S3Config, val worker: WorkerConfig, val jobs: JobConfig) {
    /**
     * Reads the section from the Ktor config.
     */
    companion object {
        /**
         * Reads the `media` section; a missing key fails startup.
         */
        fun from(config: ApplicationConfig): MediaConfig = MediaConfig(
            s3 = S3Config(
                bucket = config.property("media.s3.bucket").getString(),
                endpoint = config.property("media.s3.endpoint").getString(),
                accessKey = config.property("media.s3.accessKey").getString(),
                secretKey = config.property("media.s3.secretKey").getString(),
                presignMinutes = config.property("media.s3.presignMinutes").getString().toLong(),
            ),
            worker = WorkerConfig(
                ffmpeg = config.property("media.worker.ffmpeg").getString(),
                workDir = config.property("media.worker.workDir").getString(),
                imageWorkers = config.property("media.worker.imageWorkers").getString().toInt(),
                videoWorkers = config.property("media.worker.videoWorkers").getString().toInt(),
                pollMillis = config.property("media.worker.pollMillis").getString().toLong(),
            ),
            jobs = JobConfig(
                maxAttempts = config.property("media.jobs.maxAttempts").getString().toInt(),
                lockTimeoutSeconds = config.property("media.jobs.lockTimeoutSeconds").getString().toLong(),
                reaperSeconds = config.property("media.jobs.reaperSeconds").getString().toLong(),
                cleanupSeconds = config.property("media.jobs.cleanupSeconds").getString().toLong(),
                pendingTtlHours = config.property("media.jobs.pendingTtlHours").getString().toLong(),
            ),
        )
    }
}

/**
 * Object storage settings.
 *
 * @property bucket bucket holding uploads and renditions.
 * @property endpoint base URL signed into presigned URLs; the host is part of the signature.
 * @property accessKey S3 access key.
 * @property secretKey S3 secret key, read from the `MINIO_SECRET` alias.
 * @property presignMinutes lifetime of a presigned PUT.
 */
data class S3Config(
    val bucket: String,
    val endpoint: String,
    val accessKey: String,
    val secretKey: String,
    val presignMinutes: Long,
)

/**
 * Worker pool settings.
 *
 * @property ffmpeg path of the ffmpeg binary.
 * @property workDir parent directory of per-job scratch directories.
 * @property imageWorkers workers on the `images` queue.
 * @property videoWorkers workers on the `videos` queue.
 * @property pollMillis sleep between claims on an empty queue.
 */
data class WorkerConfig(
    val ffmpeg: String,
    val workDir: String,
    val imageWorkers: Int,
    val videoWorkers: Int,
    val pollMillis: Long,
)

/**
 * Job queue, reaper and cleanup settings.
 *
 * @property maxAttempts attempts before a job ends FAILED.
 * @property lockTimeoutSeconds age at which a RUNNING job counts as abandoned.
 * @property reaperSeconds interval between reaper runs.
 * @property cleanupSeconds interval between cleanup runs.
 * @property pendingTtlHours age at which a PENDING post is deleted.
 */
data class JobConfig(
    val maxAttempts: Int,
    val lockTimeoutSeconds: Long,
    val reaperSeconds: Long,
    val cleanupSeconds: Long,
    val pendingTtlHours: Long,
)
