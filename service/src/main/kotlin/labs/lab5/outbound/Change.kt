package labs.lab5.outbound

/**
 * One Kafka record to apply to the index.
 *
 * @property key the record key, `{"id":42}` or a bare `42`; it becomes the document id.
 * @property value the flattened row as JSON, or null for a tombstone, which deletes the document.
 */
data class Change(val key: String, val value: String?)
