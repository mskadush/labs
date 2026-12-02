package labs.lab10

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldContainInOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import labs.lab10.outbound.ffmpeg.Ffmpeg
import java.nio.file.Path

val FfmpegUnitTest by testSuite {
    val ffmpeg = Ffmpeg("ffmpeg")

    test("an image rendition scales to the width and strips metadata") {
        val args = ffmpeg.imageArgs(Path.of("/tmp/original"), 640, "w640.webp")
        args.shouldContainInOrder("-vf", "scale=640:-2", "-map_metadata", "-1", "-c:v", "libwebp")
        args.last() shouldBe "w640.webp"
    }

    test("a video rung writes its own playlist and segments") {
        val args = ffmpeg.videoArgs(Path.of("/tmp/original"), Ffmpeg.LADDER[1])
        args.shouldContainInOrder("-vf", "scale=-2:480")
        args.shouldContainInOrder("-hls_segment_filename", "480p_%03d.ts", "480p.m3u8")
    }

    test("the master playlist lists every rung from lowest to highest") {
        val master = ffmpeg.masterPlaylist()
        master shouldContain "#EXT-X-STREAM-INF:BANDWIDTH=400000,RESOLUTION=426x240\n240p.m3u8"
        master shouldContain "#EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720\n720p.m3u8"
    }
}
