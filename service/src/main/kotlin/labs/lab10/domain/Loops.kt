package labs.lab10.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import kotlin.time.Duration

private val log = LoggerFactory.getLogger("labs.lab10.Loops")

/**
 * Runs [block] every [interval] until the scope ends; a failed run is logged and the loop goes on.
 */
fun CoroutineScope.every(name: String, interval: Duration, block: suspend () -> Unit): Job = launch {
    while (isActive) {
        guarded(name, block)
        delay(interval)
    }
}

/**
 * Runs [block], logging any failure except cancellation, which is rethrown.
 */
suspend fun guarded(name: String, block: suspend () -> Unit) {
    try {
        block()
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        log.warn("{} failed: {}", name, e.toString())
    }
}
