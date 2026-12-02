package labs.lab11

import labs.outbound.persistence.Database
import java.sql.SQLException
import java.sql.Timestamp
import java.time.Instant

/**
 * Where the JDBC engines differ: how a refused second open dispute shows up.
 */
enum class SqlDialect {
    /**
     * Postgres and CockroachDB: SQLSTATE 23505 from the partial unique index.
     */
    POSTGRES,

    /**
     * MySQL: error 1062 from the unique key over the generated `open_flag`.
     */
    MYSQL,
    ;

    /**
     * Whether [e] is the unique violation of the one-open-dispute rule.
     */
    fun isDuplicate(e: SQLException): Boolean = when (this) {
        POSTGRES -> e.sqlState == PG_UNIQUE_VIOLATION
        MYSQL -> e.errorCode == MYSQL_DUPLICATE_ENTRY
    }

    /**
     * Error codes.
     */
    private companion object {
        const val PG_UNIQUE_VIOLATION = "23505"
        const val MYSQL_DUPLICATE_ENTRY = 1062
    }
}

/**
 * The Lab 11 queries over plain JDBC; one class serves Postgres, CockroachDB and MySQL.
 *
 * The SQL is portable on purpose: the engines differ in schema (see `db/lab11`), not in these statements.
 *
 * @property database the pool of the engine under test.
 * @property dialect how this engine reports the one-open violation.
 */
class JdbcDisputeRepository(private val database: Database, private val dialect: SqlDialect) : DisputeStore {

    override suspend fun findForMerchant(
        merchantId: Long,
        status: String,
        from: Instant,
        to: Instant,
    ): List<DisputeRow> = database.query { connection ->
        connection.prepareStatement(FIND_SQL).use { statement ->
            statement.setLong(1, merchantId)
            statement.setString(2, status)
            statement.setTimestamp(THIRD, Timestamp.from(from))
            statement.setTimestamp(FOURTH, Timestamp.from(to))
            statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.toRow()) } }
        }
    }

    override suspend fun get(id: Long): DisputeRow? = database.query { connection ->
        connection.prepareStatement(GET_SQL).use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().use { rows -> if (rows.next()) rows.toRow() else null }
        }
    }

    override suspend fun open(transactionId: Long, consumerId: Long, merchantId: Long): WriteResult = guarded {
        database.query { connection ->
            connection.prepareStatement(OPEN_SQL).use { statement ->
                statement.setLong(1, transactionId)
                statement.setLong(2, consumerId)
                statement.setLong(THIRD, merchantId)
                statement.executeUpdate()
            }
        }
        WriteResult.DONE
    }

    override suspend fun setStatus(id: Long, status: String): WriteResult = guarded {
        val changed = database.query { connection ->
            connection.prepareStatement(STATUS_SQL).use { statement ->
                statement.setString(1, status)
                statement.setLong(2, id)
                statement.executeUpdate()
            }
        }
        if (changed == 0) WriteResult.NOT_FOUND else WriteResult.DONE
    }

    private suspend fun guarded(block: suspend () -> WriteResult): WriteResult = try {
        block()
    } catch (e: SQLException) {
        if (dialect.isDuplicate(e)) WriteResult.DUPLICATE_OPEN else throw e
    }

    private fun java.sql.ResultSet.toRow() = DisputeRow(
        id = getLong(1),
        consumerId = getLong(2),
        status = getString(THIRD),
        createdAt = getTimestamp(FOURTH).toInstant(),
    )

    /**
     * SQL text.
     */
    private companion object {
        const val THIRD = 3
        const val FOURTH = 4
        const val FIND_SQL = """
            SELECT id, consumer_id, status, created_at
            FROM disputes
            WHERE merchant_id = ? AND status = ? AND created_at >= ? AND created_at < ?
            ORDER BY created_at
            LIMIT 50
        """
        const val GET_SQL = "SELECT id, consumer_id, status, created_at FROM disputes WHERE id = ?"
        const val OPEN_SQL = """
            INSERT INTO disputes (transaction_id, consumer_id, merchant_id, status, created_at, updated_at)
            VALUES (?, ?, ?, 'OPEN', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
        """
        const val STATUS_SQL =
            "UPDATE disputes SET status = ?, version = version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
    }
}
