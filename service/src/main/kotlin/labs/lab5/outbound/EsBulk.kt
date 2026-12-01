package labs.lab5.outbound

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * One Kafka record to apply to the index.
 *
 * @property key the record key, `{"id":42}` or a bare `42`; it becomes the document id.
 * @property value the flattened row as JSON, or null for a tombstone, which deletes the document.
 */
data class Change(val key: String, val value: String?)

/**
 * Turns a record key into the Elasticsearch document id (what the Connect `ExtractField$Key` transform does).
 */
fun documentId(key: String): String {
    val element = Json.parseToJsonElement(key)
    val id = if (element is JsonObject) element.getValue("id") else element
    return id.jsonPrimitive.content
}

/**
 * Builds the NDJSON body of an Elasticsearch `_bulk` call: an index action per row, a delete per tombstone.
 *
 * The same id always lands on the same document, so replaying a topic overwrites rather than duplicates.
 */
fun bulkBody(index: String, changes: List<Change>): String = buildString {
    changes.forEach { change ->
        val verb = if (change.value == null) "delete" else "index"
        val action = buildJsonObject {
            putJsonObject(verb) {
                put("_index", index)
                put("_id", documentId(change.key))
            }
        }
        append(action.toString()).append('\n')
        change.value?.let { append(it).append('\n') }
    }
}
