package labs.lab10.outbound.s3

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import labs.lab10.config.S3Config
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.core.sync.ResponseTransformer
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Configuration
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest
import java.net.URI
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

/**
 * The MinIO bucket: presigned uploads, and blocking object calls run off the request thread.
 *
 * The presigned host comes from `endpoint` and is part of the signature, so clients must reach that same host.
 *
 * @property config bucket, endpoint and credentials.
 * @property io the dispatcher blocking SDK calls run on.
 */
class MediaStore(private val config: S3Config, private val io: CoroutineDispatcher = Dispatchers.IO) :
    AutoCloseable {
    private val credentials = StaticCredentialsProvider.create(
        AwsBasicCredentials.create(config.accessKey, config.secretKey),
    )
    private val presigner = S3Presigner
        .builder()
        .endpointOverride(URI.create(config.endpoint))
        .region(Region.US_EAST_1)
        .credentialsProvider(credentials)
        .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
        .build()
    private val client = S3Client
        .builder()
        .endpointOverride(URI.create(config.endpoint))
        .region(Region.US_EAST_1)
        .credentialsProvider(credentials)
        .forcePathStyle(true)
        .build()

    /**
     * Signs a PUT of [key] for the configured lifetime.
     */
    fun presignPut(key: String): URL {
        val put = PutObjectRequest
            .builder()
            .bucket(config.bucket)
            .key(key)
            .build()
        val request = PutObjectPresignRequest
            .builder()
            .signatureDuration(Duration.ofMinutes(config.presignMinutes))
            .putObjectRequest(put)
            .build()
        val signed: PresignedPutObjectRequest = presigner.presignPutObject(request)
        return signed.url()
    }

    /**
     * The unsigned URL of a rendition; the bucket allows anonymous download in this lab.
     */
    fun publicUrl(key: String): String = "${config.endpoint}/${config.bucket}/$key"

    /**
     * Downloads [key] to [target], which must not exist yet.
     */
    suspend fun download(key: String, target: Path) {
        val request = GetObjectRequest
            .builder()
            .bucket(config.bucket)
            .key(key)
            .build()
        withContext(io) { client.getObject(request, ResponseTransformer.toFile(target)) }
    }

    /**
     * Uploads [file] as [key] and returns its size in bytes.
     */
    suspend fun upload(key: String, file: Path, contentType: String): Long = withContext(io) {
        val request = PutObjectRequest
            .builder()
            .bucket(config.bucket)
            .key(key)
            .contentType(contentType)
            .build()
        client.putObject(request, RequestBody.fromFile(file))
        Files.size(file)
    }

    /**
     * Deletes [key]; a missing object is not an error.
     */
    suspend fun delete(key: String) {
        val request = DeleteObjectRequest
            .builder()
            .bucket(config.bucket)
            .key(key)
            .build()
        withContext(io) { client.deleteObject(request) }
    }

    override fun close() {
        presigner.close()
        client.close()
    }
}
