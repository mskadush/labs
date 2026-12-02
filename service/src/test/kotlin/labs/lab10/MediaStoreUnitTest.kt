package labs.lab10

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import labs.lab10.config.S3Config
import labs.lab10.outbound.s3.MediaStore

val MediaStoreUnitTest by testSuite {
    val store = MediaStore(S3Config("media", "http://localhost:9000", "minio", "minio123", 10))

    test("a presigned PUT is path-style on the configured host and lasts ten minutes") {
        val url = store.presignPut("uploads/abc").toString()
        url shouldStartWith "http://localhost:9000/media/uploads/abc?"
        url shouldContain "X-Amz-Expires=600"
        url shouldContain "X-Amz-Signature="
    }

    test("a rendition URL is unsigned") {
        store.publicUrl("abc/w640.webp") shouldStartWith "http://localhost:9000/media/abc/w640.webp"
    }
}
