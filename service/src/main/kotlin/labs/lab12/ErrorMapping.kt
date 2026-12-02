package labs.lab12

import io.ktor.http.HttpStatusCode
import io.ktor.server.plugins.statuspages.StatusPagesConfig
import io.ktor.server.response.respondText
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("labs.lab12.ErrorMapping")

/**
 * Raised when a dispute id already exists.
 *
 * @property disputeId the id that clashed.
 */
class DuplicateKeyException(val disputeId: Long) : Exception("DuplicateKey: dispute already exists")

/**
 * Maps [DuplicateKeyException] to a 409 and the one ERROR log line Lab 12a searches for.
 *
 * The dispute id is in the line, not in a Loki label.
 */
fun StatusPagesConfig.duplicateKeyMapping() {
    exception<DuplicateKeyException> { call, cause ->
        log.error("DuplicateKey dispute_id={}", cause.disputeId)
        call.respondText("duplicate", status = HttpStatusCode.Conflict)
    }
}
