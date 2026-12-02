package labs.lab12.outbound

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import labs.lab12.config.Lab12Config
import labs.outbound.persistence.Database

private const val POOL_SIZE = 4
private const val PARAM_LIMIT = 3
private const val NO_RETRY = -1L

private const val NEAREST = "SELECT post_id FROM post_vectors WHERE post_id <> ? " +
    "ORDER BY embedding <=> (SELECT embedding FROM post_vectors WHERE post_id = ?) LIMIT ?"

/**
 * How a nearest-neighbour query is answered.
 *
 * @property indexSql the statement that builds this mode's index; null for exact.
 */
enum class VectorMode(val indexSql: String?) {
    /**
     * Sequential scan: exact, the recall reference.
     */
    EXACT(null),

    /**
     * IVFFlat index.
     */
    IVFFLAT(
        "CREATE INDEX post_vectors_ivfflat ON post_vectors " +
            "USING ivfflat (embedding vector_cosine_ops) WITH (lists = 1000)",
    ),

    /**
     * HNSW index.
     */
    HNSW("CREATE INDEX post_vectors_hnsw ON post_vectors USING hnsw (embedding vector_cosine_ops)"),
}

/**
 * Share of the exact top-k that the approximate answer also returns.
 */
fun recall(exact: List<Long>, approx: List<Long>): Double {
    if (exact.isEmpty()) return 1.0
    val shared = approx.toSet().intersect(exact.toSet())
    return shared.size.toDouble() / exact.size
}

/**
 * pgvector queries and index builds on the vector database.
 *
 * @property database the pgvector pool.
 */
class VectorStore(private val database: Database) : AutoCloseable {

    /**
     * Drops both indexes, then builds [mode]'s index (none for exact); returns after the build.
     */
    suspend fun buildIndex(mode: VectorMode): Unit = database.query { connection ->
        connection.createStatement().use { statement ->
            statement.execute("SET maintenance_work_mem = '2GB'")
            statement.execute("DROP INDEX IF EXISTS post_vectors_ivfflat, post_vectors_hnsw")
            mode.indexSql?.let { statement.execute(it) }
        }
        Unit
    }

    /**
     * Returns the [k] posts nearest to [queryPost] by cosine distance.
     * [ef] and [probes] tune HNSW and IVFFlat; exact mode switches index scans off.
     */
    suspend fun nearest(queryPost: Long, k: Int, mode: VectorMode, ef: Int, probes: Int): List<Long> =
        database.query { connection ->
            connection.autoCommit = false
            connection.prepareStatement("SELECT set_config(?, ?, true)").use { statement ->
                settings(mode, ef, probes).forEach { (name, value) ->
                    statement.setString(1, name)
                    statement.setString(2, value)
                    statement.execute()
                }
            }
            val ids = connection.prepareStatement(NEAREST).use { statement ->
                statement.setLong(1, queryPost)
                statement.setLong(2, queryPost)
                statement.setInt(PARAM_LIMIT, k)
                statement.executeQuery().use { rows ->
                    generateSequence { if (rows.next()) rows.getLong(1) else null }.toList()
                }
            }
            connection.commit()
            ids
        }

    private fun settings(mode: VectorMode, ef: Int, probes: Int): Map<String, String> = when (mode) {
        VectorMode.EXACT -> mapOf("enable_indexscan" to "off", "enable_bitmapscan" to "off")
        VectorMode.IVFFLAT -> mapOf("ivfflat.probes" to probes.toString())
        VectorMode.HNSW -> mapOf("hnsw.ef_search" to ef.toString())
    }

    override fun close() = database.close()

    /**
     * Opens the pgvector pool.
     */
    companion object {
        /**
         * Opens a pool that tolerates the database being down at startup; no migrations run on it.
         */
        fun open(config: Lab12Config): VectorStore = VectorStore(
            Database(
                HikariDataSource(
                    HikariConfig().apply {
                        jdbcUrl = config.vectorsUrl
                        username = config.vectorsUser
                        password = config.vectorsPassword
                        maximumPoolSize = POOL_SIZE
                        initializationFailTimeout = NO_RETRY
                        poolName = "vectors"
                    },
                ),
            ),
        )
    }
}
