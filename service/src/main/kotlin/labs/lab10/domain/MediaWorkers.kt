package labs.lab10.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import labs.lab10.config.JobConfig
import labs.lab10.config.WorkerConfig
import labs.lab10.outbound.persistence.MediaRepository
import org.slf4j.LoggerFactory
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val log = LoggerFactory.getLogger("labs.lab10.MediaWorkers")

/**
 * The worker pools and the background loops: reaper, cleanup and the queue-depth refresh.
 *
 * @property repository posts and the job queue.
 * @property processor renders one job.
 * @property metrics counters and timers.
 * @property worker pool sizes and poll interval.
 * @property jobs reaper and cleanup intervals.
 * @property onPurged called with each PENDING post the cleanup deleted, to drop its object.
 */
class MediaWorkers(
    private val repository: MediaRepository,
    private val processor: MediaProcessor,
    private val metrics: MediaMetrics,
    private val worker: WorkerConfig,
    private val jobs: JobConfig,
    private val onPurged: suspend (UUID) -> Unit,
) {
    /**
     * Launches every worker and loop in [scope].
     */
    fun start(scope: CoroutineScope) {
        repeat(worker.imageWorkers) { scope.launch { work(MediaKind.IMAGE) } }
        repeat(worker.videoWorkers) { scope.launch { work(MediaKind.VIDEO) } }
        scope.every("reaper", jobs.reaperSeconds.seconds) { reap() }
        scope.every("cleanup", jobs.cleanupSeconds.seconds) { cleanup() }
        scope.every("queue depth", worker.pollMillis.milliseconds) {
            metrics.setDepth(repository.queueDepth())
        }
    }

    private suspend fun reap() {
        val reaped = repository.reap()
        if (reaped.requeued + reaped.failed > 0) {
            log.warn("reaper requeued {}, failed {}", reaped.requeued, reaped.failed)
        }
    }

    private suspend fun cleanup() = repository.purgePending().forEach { guarded("purge") { onPurged(it) } }

    private suspend fun work(kind: MediaKind) {
        while (currentCoroutineContext().isActive) {
            val claimed = claim(kind)
            if (claimed == null) delay(worker.pollMillis) else guarded("job ${claimed.id}") { run(claimed) }
        }
    }

    private suspend fun claim(kind: MediaKind): MediaJob? = try {
        repository.claim(kind)
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        log.warn("claim {} failed: {}", kind.queue, e.toString())
        null
    }

    private suspend fun run(job: MediaJob) {
        val processed = try {
            processor.process(job)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            log.warn("job {} failed: {}", job.id, e.toString())
            Processed.Rejected(e.toString())
        }
        when (processed) {
            is Processed.Ready -> {
                val seconds = repository.complete(job.id, Json.encodeToString(processed.renditions))
                metrics.ready(job.kind, seconds)
                metrics.jobFinished(job.kind.queue, DONE)
            }

            is Processed.Rejected -> {
                log.warn("job {} rejected: {}", job.id, processed.reason)
                val outcome = repository.retryOrFail(job.id)
                metrics.jobFinished(job.kind.queue, outcome.name.lowercase())
            }
        }
    }

    /**
     * Outcome labels of `media_jobs_total`.
     */
    private companion object {
        const val DONE = "done"
    }
}
