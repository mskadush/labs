package labs.lab12.outbound

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.neo4j.driver.AuthTokens
import org.neo4j.driver.Driver
import org.neo4j.driver.GraphDatabase
import org.neo4j.driver.Query
import org.neo4j.driver.TransactionConfig
import org.neo4j.driver.Values
import java.time.Duration

/**
 * Multi-hop traversal in Neo4j through the Java driver, blocking calls moved off the request thread.
 *
 * @property driver the Bolt driver; it connects on first use.
 * @property io the dispatcher blocking driver calls run on.
 */
class Neo4jGraph(
    private val driver: Driver,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AutoCloseable {

    /**
     * Counts distinct people reachable within [hops] follows that [userId] does not follow directly.
     * A server-side timeout surfaces as a Neo4j exception.
     */
    suspend fun reach(userId: Long, hops: Int, timeoutSeconds: Long): Long = withContext(io) {
        val text = "MATCH (me:User {id: \$id})-[:FOLLOWS*1..$hops]->(x) " +
            "WHERE x <> me AND NOT (me)-[:FOLLOWS]->(x) RETURN count(DISTINCT x) AS reach"
        val config = TransactionConfig.builder().withTimeout(Duration.ofSeconds(timeoutSeconds)).build()
        driver.session().use { session ->
            session.run(Query(text, Values.parameters("id", userId)), config).single()["reach"].asLong()
        }
    }

    override fun close() = driver.close()

    /**
     * Builds drivers.
     */
    companion object {
        /**
         * Creates the driver; no connection is opened until the first query.
         */
        fun open(uri: String, user: String, password: String): Neo4jGraph =
            Neo4jGraph(GraphDatabase.driver(uri, AuthTokens.basic(user, password)))
    }
}
