package labs.lab12

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.routing.routing
import io.micrometer.core.instrument.MeterRegistry
import labs.lab12.config.Lab12Config
import labs.lab12.inbound.analyticsRoutes
import labs.lab12.inbound.feedRoutes
import labs.lab12.inbound.graphRoutes
import labs.lab12.inbound.lab12Errors
import labs.lab12.inbound.vectorRoutes
import labs.lab12.outbound.ClickHouseClient
import labs.lab12.outbound.FeedService
import labs.lab12.outbound.Followers
import labs.lab12.outbound.Lab12Metrics
import labs.lab12.outbound.Neo4jGraph
import labs.lab12.outbound.PgGraph
import labs.lab12.outbound.ScyllaFeed
import labs.lab12.outbound.VectorStore
import labs.outbound.persistence.Database

/**
 * Wires Labs 12c to 12f. Every store client connects on first use, so a lab runs with only its own profile up.
 */
fun Application.lab12(database: Database, registry: MeterRegistry) {
    val config = Lab12Config.from(environment.config)
    val metrics = Lab12Metrics(registry)
    val http = HttpClient(CIO)
    val neo4j = Neo4jGraph.open(config.neo4jUri, config.neo4jUser, config.neo4jPassword)
    val scylla = ScyllaFeed(config)
    val vectors = VectorStore.open(config)
    val followers = Followers(database)
    val clickhouse = ClickHouseClient(http, config.clickhouseUrl, config.clickhouseUser, config.clickhousePassword)
    lab12Errors()
    monitor.subscribe(ApplicationStopped) {
        http.close()
        neo4j.close()
        scylla.close()
        vectors.close()
    }
    routing {
        analyticsRoutes(database, clickhouse, metrics)
        graphRoutes(PgGraph(database), neo4j, metrics)
        feedRoutes(FeedService(followers, scylla, registry), followers)
        vectorRoutes(vectors, metrics)
    }
}
