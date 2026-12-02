package labs.lab12.outbound

import labs.outbound.persistence.Database

/**
 * Runs a query that returns one bigint and returns it; [timeoutSeconds] of 0 means no limit.
 */
suspend fun Database.scalarLong(sql: String, timeoutSeconds: Int = 0): Long = query { connection ->
    connection.createStatement().use { statement ->
        statement.queryTimeout = timeoutSeconds
        statement.executeQuery(sql).use { rows ->
            rows.next()
            rows.getLong(1)
        }
    }
}
