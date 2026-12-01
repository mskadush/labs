package labs.lab9

/**
 * A Redis stream id, `{millis}-{sequence}`, ordered the way Redis orders it.
 *
 * @property millis the millisecond part.
 * @property sequence the sequence within that millisecond.
 */
data class StreamId(val millis: Long, val sequence: Long) : Comparable<StreamId> {
    override fun compareTo(other: StreamId): Int = compareValuesBy(this, other, StreamId::millis, StreamId::sequence)

    /**
     * Factory helpers.
     */
    companion object {
        /**
         * Parses `{millis}-{sequence}`; a bare `{millis}` means sequence 0.
         */
        fun parse(raw: String): StreamId {
            val parts = raw.split('-', limit = 2)
            return StreamId(parts[0].toLong(), parts.getOrElse(1) { "0" }.toLong())
        }
    }
}

/**
 * One event on its way to a consumer: the stream entry plus when the core emitted it.
 *
 * @property consumerId who the event is for.
 * @property eventId the stream id, which doubles as the SSE event id.
 * @property emittedAt epoch millis when the core appended it.
 * @property data the SSE data line, `{disputeId}:{status}`.
 */
data class Delivery(val consumerId: Long, val eventId: String, val emittedAt: Long, val data: String) {
    /**
     * The pub/sub wire form; `data` is last so it may contain the separator.
     */
    fun encode(): String = listOf(consumerId, eventId, emittedAt, data).joinToString(SEPARATOR)

    /**
     * Factory helpers.
     */
    companion object {
        private const val SEPARATOR = "|"
        private const val FIELDS = 4
        private const val EMITTED_PART = 2
        private const val DATA_PART = 3

        /**
         * Parses the form [encode] writes.
         */
        fun decode(raw: String): Delivery {
            val parts = raw.split(SEPARATOR, limit = FIELDS)
            return Delivery(parts[0].toLong(), parts[1], parts[EMITTED_PART].toLong(), parts[DATA_PART])
        }
    }
}
