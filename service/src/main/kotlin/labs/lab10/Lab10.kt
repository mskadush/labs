package labs.lab10

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.routing.routing
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import labs.lab10.config.MediaConfig
import labs.lab10.domain.MediaMetrics
import labs.lab10.domain.MediaProcessor
import labs.lab10.domain.MediaService
import labs.lab10.domain.MediaWorkers
import labs.lab10.inbound.http.mediaRoutes
import labs.lab10.outbound.ffmpeg.Ffmpeg
import labs.lab10.outbound.persistence.MediaRepository
import labs.lab10.outbound.s3.MediaStore
import labs.outbound.persistence.Database
import java.nio.file.Path
import java.time.Clock
import java.time.Duration

/**
 * Wires Lab 10: the media routes, the worker pools and the reaper and cleanup loops.
 *
 * The loops run in their own supervised scope, which stops with the application.
 */
fun Application.lab10(database: Database, registry: MeterRegistry, io: CoroutineDispatcher = Dispatchers.IO) {
    val config = MediaConfig.from(environment.config)
    val repository = MediaRepository(database, Clock.systemUTC(), config.jobs)
    val store = MediaStore(config.s3, io)
    val metrics = MediaMetrics(registry)
    val service = MediaService(repository, store)
    val processor = MediaProcessor(store, Ffmpeg(config.worker.ffmpeg), metrics, Path.of(config.worker.workDir))
    val scope = CoroutineScope(SupervisorJob() + io)
    MediaWorkers(repository, processor, metrics, config.worker, config.jobs, service::dropOriginal).start(scope)
    monitor.subscribe(ApplicationStopped) {
        scope.cancel()
        store.close()
    }
    routing { mediaRoutes(service, Duration.ofMinutes(config.s3.presignMinutes).seconds) }
}
