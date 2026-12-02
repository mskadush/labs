package labs.lab10.domain

import labs.lab10.outbound.ffmpeg.Ffmpeg
import labs.lab10.outbound.ffmpeg.FfmpegResult
import labs.lab10.outbound.s3.MediaStore
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/**
 * Turns one uploaded original into renditions and puts them back in the bucket under `{postId}/`.
 *
 * @property store the bucket.
 * @property ffmpeg the command runner.
 * @property metrics byte counters per rendition.
 * @property workDir parent of the per-job scratch directories.
 */
class MediaProcessor(
    private val store: MediaStore,
    private val ffmpeg: Ffmpeg,
    private val metrics: MediaMetrics,
    private val workDir: Path,
) {
    /**
     * Downloads the original, renders it and uploads the result; the scratch directory is always removed.
     */
    @OptIn(kotlin.io.path.ExperimentalPathApi::class)
    suspend fun process(job: MediaJob): Processed {
        Files.createDirectories(workDir)
        val dir = Files.createTempDirectory(workDir, "job-${job.id}-")
        try {
            val original = dir.resolve("original")
            store.download(uploadKey(job), original)
            metrics.stored("original", Files.size(original))
            return when (job.kind) {
                MediaKind.IMAGE -> images(job, original, dir)
                MediaKind.VIDEO -> video(job, original, dir)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private suspend fun images(job: MediaJob, original: Path, dir: Path): Processed {
        val renditions = linkedMapOf<String, String>()
        for (width in Ffmpeg.IMAGE_WIDTHS) {
            val file = "w$width.webp"
            val result = ffmpeg.run(ffmpeg.imageArgs(original, width, file), dir)
            if (result is FfmpegResult.Failed) return Processed.Rejected(result.tail)
            renditions["w$width"] = put(job, dir.resolve(file), "w$width", WEBP)
        }
        return Processed.Ready(renditions)
    }

    private suspend fun video(job: MediaJob, original: Path, dir: Path): Processed {
        val renditions = linkedMapOf<String, String>()
        for (rung in Ffmpeg.LADDER) {
            val result = ffmpeg.run(ffmpeg.videoArgs(original, rung), dir)
            if (result is FfmpegResult.Failed) return Processed.Rejected(result.tail)
            val files = dir.listDirectoryEntries("${rung.name}*").filter { it.isRegularFile() }
            files.forEach { put(job, it, rung.name, contentType(it)) }
            renditions[rung.name] = "${job.postId}/${rung.name}.m3u8"
        }
        val master = dir.resolve(MASTER)
        Files.writeString(master, ffmpeg.masterPlaylist())
        renditions["master"] = put(job, master, "master", HLS)
        return Processed.Ready(renditions)
    }

    private suspend fun put(job: MediaJob, file: Path, rendition: String, contentType: String): String {
        val key = "${job.postId}/${file.name}"
        metrics.stored(rendition, store.upload(key, file, contentType))
        return key
    }

    private fun contentType(file: Path) = if (file.extension == "ts") MPEG_TS else HLS

    /**
     * Object keys and content types.
     */
    companion object {
        private const val WEBP = "image/webp"
        private const val HLS = "application/vnd.apple.mpegurl"
        private const val MPEG_TS = "video/mp2t"
        private const val MASTER = "master.m3u8"

        /**
         * The key a client uploads the original to.
         */
        fun uploadKey(job: MediaJob): String = "uploads/${job.postId}"
    }
}
