package labs.lab11

import com.mongodb.ErrorCategory
import com.mongodb.MongoWriteException
import com.mongodb.client.model.Filters
import com.mongodb.client.model.IndexOptions
import com.mongodb.client.model.Indexes
import com.mongodb.client.model.Sorts
import com.mongodb.client.model.Updates
import com.mongodb.kotlin.client.coroutine.MongoClient
import com.mongodb.kotlin.client.coroutine.MongoCollection
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.toList
import org.bson.Document
import java.time.Instant
import java.util.Date
import java.util.concurrent.atomic.AtomicLong

/**
 * The Lab 11 queries on MongoDB.
 *
 * The one-open rule is a unique partial index over the explicit boolean `open`; ids come from a counter seeded
 * with the highest imported id, which is right for one app instance.
 *
 * @property client the driver client, closed with the app.
 * @property disputes the `disputes` collection.
 * @property nextId the last id handed out.
 */
class MongoDisputeRepository private constructor(
    private val client: MongoClient,
    private val disputes: MongoCollection<Document>,
    private val nextId: AtomicLong,
) : DisputeStore,
    AutoCloseable {

    override suspend fun findForMerchant(
        merchantId: Long,
        status: String,
        from: Instant,
        to: Instant,
    ): List<DisputeRow> = disputes
        .find(
            Filters.and(
                Filters.eq("merchant_id", merchantId),
                Filters.eq("status", status),
                Filters.gte("created_at", Date.from(from)),
                Filters.lt("created_at", Date.from(to)),
            ),
        ).sort(Sorts.ascending("created_at"))
        .limit(PAGE)
        .toList()
        .map { it.toRow() }

    override suspend fun get(id: Long): DisputeRow? = disputes.find(Filters.eq("id", id)).firstOrNull()?.toRow()

    override suspend fun open(transactionId: Long, consumerId: Long, merchantId: Long): WriteResult = guarded {
        val now = Date()
        disputes.insertOne(
            Document("id", nextId.incrementAndGet())
                .append("transaction_id", transactionId)
                .append("consumer_id", consumerId)
                .append("merchant_id", merchantId)
                .append("status", "OPEN")
                .append("open", true)
                .append("version", 0)
                .append("created_at", now)
                .append("updated_at", now),
        )
        WriteResult.DONE
    }

    override suspend fun setStatus(id: Long, status: String): WriteResult = guarded {
        val result = disputes.updateOne(
            Filters.eq("id", id),
            Updates.combine(
                Updates.set("status", status),
                Updates.set("open", status != "CLOSED"),
                Updates.set("updated_at", Date()),
                Updates.inc("version", 1),
            ),
        )
        if (result.matchedCount == 0L) WriteResult.NOT_FOUND else WriteResult.DONE
    }

    override fun close() = client.close()

    private suspend fun guarded(block: suspend () -> WriteResult): WriteResult = try {
        block()
    } catch (e: MongoWriteException) {
        if (e.error.category == ErrorCategory.DUPLICATE_KEY) WriteResult.DUPLICATE_OPEN else throw e
    }

    private fun Document.toRow() = DisputeRow(
        id = (get("id") as Number).toLong(),
        consumerId = (get("consumer_id") as Number).toLong(),
        status = getString("status"),
        createdAt = getDate("created_at").toInstant(),
    )

    /**
     * Connects, makes the indexes and seeds the id counter.
     */
    companion object {
        private const val PAGE = 50

        /**
         * Opens the client and creates the `id` index and the `one_open_dispute` partial index when absent.
         */
        suspend fun connect(config: StoreConfig.Mongo): MongoDisputeRepository {
            val client = MongoClient.create(config.uri)
            val disputes = client.getDatabase(config.database).getCollection<Document>("disputes")
            disputes.createIndex(Indexes.ascending("id"), IndexOptions().unique(true).name("id_unique"))
            disputes.createIndex(
                Indexes.ascending("consumer_id", "transaction_id"),
                IndexOptions()
                    .unique(true)
                    .partialFilterExpression(Filters.eq("open", true))
                    .name("one_open_dispute"),
            )
            val highest = disputes.find().sort(Sorts.descending("id")).limit(1).firstOrNull()
            return MongoDisputeRepository(client, disputes, AtomicLong((highest?.get("id") as Number?)?.toLong() ?: 0L))
        }
    }
}
