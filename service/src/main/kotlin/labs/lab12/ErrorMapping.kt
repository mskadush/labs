package labs.lab12

import io.ktor.http.HttpStatusCode
import io.ktor.server.plugins.statuspages.StatusPagesConfig
import io.ktor.server.response.respondText
import io.opentelemetry.api.trace.Span
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("labs.lab12.ErrorMapping")

/**
 * Raised when a dispute id already exists.
 *
 * @property disputeId the id that clashed.
 * @property span the request span at the throw; its span has ended by the time the mapping logs.
 */
class DuplicateKeyException(val disputeId: Long, val span: Span = Span.current()) :
    Exception("DuplicateKey: dispute already exists")

/**
 * Maps [DuplicateKeyException] to a 409 and the one ERROR log line Lab 12a searches for.
 *
 * The dispute id is in the line, not in a Loki label.
 */
fun StatusPagesConfig.duplicateKeyMapping() {
    exception<DuplicateKeyException> { call, cause ->
        cause.span.makeCurrent().use { log.error("DuplicateKey dispute_id={}", cause.disputeId) }
        call.respondText("duplicate", status = HttpStatusCode.Conflict)
    }
}
