package labs.lab12.inbound

import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import labs.lab12.outbound.ClickHouseClient
import labs.lab12.outbound.Lab12Metrics
import labs.lab12.outbound.scalarLong
import labs.outbound.persistence.Database
import java.util.Locale

private const val PG_MONTHLY = "SELECT count(*) FROM (SELECT merchant_id, date_trunc('month', created_at) AS month, " +
    "count(*) FROM disputes GROUP BY 1, 2) t"
private const val CH_MONTHLY = "SELECT count() FROM (SELECT merchant_id, toStartOfMonth(created_at) AS month, " +
    "count() FROM disputes_olap %s GROUP BY merchant_id, month)"
private const val CH_BYTES = "SELECT sum(bytes_on_disk) FROM system.parts WHERE table = 'disputes_olap' AND active"
private const val PG_BYTES = "SELECT pg_total_relation_size('disputes')"

/**
 * Lab 12c: the same monthly aggregate in Postgres and ClickHouse, plus sizes and row counts.
 * ClickHouse runs `FINAL` by default so replayed updates do not double-count; pass `final=false` to see them.
 */
fun Route.analyticsRoutes(database: Database, clickhouse: ClickHouseClient, metrics: Lab12Metrics) {
    get("/lab12/c/monthly") {
        val store = call.request.queryParameters["store"]
        val final = call.request.queryParameters["final"] != "false"
        val timed = when (store) {
            "pg" -> metrics.timed("c", "pg") { database.scalarLong(PG_MONTHLY) }

            "ch" -> metrics.timed("c", if (final) "ch-final" else "ch") {
                clickhouse.scalar(CH_MONTHLY.format(Locale.ROOT, if (final) "FINAL" else ""))
            }

            else -> return@get call.respondBad("store must be pg or ch")
        }
        call.respondJson(
            buildJsonObject {
                put("store", store)
                put("groups", timed.value)
                put("millis", timed.millis)
            },
        )
    }
    get("/lab12/c/sizes") {
        val pg = database.scalarLong(PG_BYTES)
        val ch = clickhouse.scalar(CH_BYTES)
        call.respondJson(
            buildJsonObject {
                put("postgresBytes", pg)
                put("clickhouseBytes", ch)
                put("ratio", if (ch == 0L) 0.0 else pg.toDouble() / ch)
            },
        )
    }
    get("/lab12/c/counts") {
        val pg = database.scalarLong("SELECT count(*) FROM disputes")
        val ch = clickhouse.scalar("SELECT count() FROM disputes_olap FINAL")
        call.respondJson(
            buildJsonObject {
                put("postgres", pg)
                put("clickhouse", ch)
            },
        )
    }
}
