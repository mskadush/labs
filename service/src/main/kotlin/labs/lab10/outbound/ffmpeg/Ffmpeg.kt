package labs.lab10.outbound.ffmpeg

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path

/**
 * One HLS ladder rung.
 *
 * @property height output height in pixels.
 * @property width output width for the master playlist.
 * @property bandwidth peak bits per second for the master playlist.
 */
data class Rung(val height: Int, val width: Int, val bandwidth: Int) {
    /**
     * The rung's name, which prefixes its files.
     */
    val name: String get() = "${height}p"
}

/**
 * How an ffmpeg run ended.
 */
sealed interface FfmpegResult {
    /**
     * Exit code 0.
     */
    data object Ok : FfmpegResult

    /**
     * A non-zero exit.
     *
     * @property tail the end of ffmpeg's error output.
     */
    data class Failed(val tail: String) : FfmpegResult
}

/**
 * Builds and runs the worker's ffmpeg commands.
 *
 * @property binary path of the ffmpeg executable.
 * @property io the dispatcher the blocking process wait runs on.
 */
class Ffmpeg(private val binary: String, private val io: CoroutineDispatcher = Dispatchers.IO) {
    /**
     * A WebP rendition [width] pixels wide with all metadata stripped.
     */
    fun imageArgs(input: Path, width: Int, output: String): List<String> = listOf(
        binary, "-nostdin", "-loglevel", "error", "-y", "-i", input.toString(),
        "-vf", "scale=$width:-2", "-map_metadata", "-1", "-c:v", "libwebp", "-quality", "80", output,
    )

    /**
     * One HLS rung as `<name>.m3u8` plus `<name>_NNN.ts` segments, written into the working directory.
     */
    fun videoArgs(input: Path, rung: Rung): List<String> = listOf(
        binary, "-nostdin", "-loglevel", "error", "-y", "-i", input.toString(),
        "-vf", "scale=-2:${rung.height}", "-c:v", "libx264", "-preset", "veryfast", "-crf", "23",
        "-c:a", "aac", "-b:a", "96k", "-hls_time", "4", "-hls_playlist_type", "vod",
        "-hls_segment_filename", "${rung.name}_%03d.ts", "${rung.name}.m3u8",
    )

    /**
     * The master playlist over every rung of [LADDER].
     */
    fun masterPlaylist(): String = buildString {
        appendLine("#EXTM3U")
        LADDER.forEach { rung ->
            appendLine("#EXT-X-STREAM-INF:BANDWIDTH=${rung.bandwidth},RESOLUTION=${rung.width}x${rung.height}")
            appendLine("${rung.name}.m3u8")
        }
    }

    /**
     * Runs [args] with [dir] as the working directory and waits for the exit.
     */
    suspend fun run(args: List<String>, dir: Path): FfmpegResult = withContext(io) {
        val process = ProcessBuilder(args).directory(dir.toFile()).redirectErrorStream(true).start()
        try {
            val output = process.inputStream.bufferedReader().readText()
            if (process.waitFor() == 0) FfmpegResult.Ok else FfmpegResult.Failed(output.takeLast(TAIL))
        } finally {
            process.destroyForcibly()
        }
    }

    /**
     * The rendition widths and the HLS ladder.
     */
    companion object {
        private const val TAIL = 500

        /**

         * Image widths in pixels.

         */
        val IMAGE_WIDTHS = listOf(320, 640, 1080)

        /**

         * Video rungs, lowest first.

         */
        val LADDER = listOf(Rung(240, 426, 400_000), Rung(480, 854, 1_200_000), Rung(720, 1280, 2_800_000))
    }
}
