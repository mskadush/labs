package labs.lab9

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray

private const val DEFAULT_CONNECTIONS = 5000
private const val DEFAULT_CONSUMERS = 4000
private const val DEFAULT_DURATION = 120L
private const val RECONNECT_DELAY_MS = 500L
private const val REPORT_EVERY_SECONDS = 5L

/**
 * Load generator for Lab 9: opens SSE streams, counts events per consumer, reconnects with `Last-Event-ID`.
 *
 * Args as `key=value`: connections, consumers, ports (comma list), host, duration (seconds).
 */
fun main(args: Array<String>) {
    val options = args.associate { it.substringBefore('=') to it.substringAfter('=') }
    val connections = options["connections"]?.toInt() ?: DEFAULT_CONNECTIONS
    val consumers = options["consumers"]?.toInt() ?: DEFAULT_CONSUMERS
    val ports = (options["ports"] ?: "8091,8092").split(',').map { it.toInt() }
    val host = options["host"] ?: "localhost"
    val duration = options["duration"]?.toLong() ?: DEFAULT_DURATION

    val received = AtomicLongArray(consumers + 1)
    val reconnects = AtomicLong()
    val client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
    val pool = Executors.newVirtualThreadPerTaskExecutor()
    val deadline = System.currentTimeMillis() + duration * 1000

    repeat(connections) { index ->
        val consumerId = index % consumers + 1
        // The second stream of a consumer starts on the next port, so devices land on different gateways.
        val firstPort = (index + index / consumers) % ports.size
        pool.submit {
            var attempt = 0
            var lastEventId: String? = null
            while (System.currentTimeMillis() < deadline) {
                val port = ports[(firstPort + attempt) % ports.size]
                lastEventId = readStream(client, URI("http://$host:$port/stream?consumerId=$consumerId"), lastEventId) {
                    received.incrementAndGet(consumerId)
                }
                attempt++
                reconnects.incrementAndGet()
                Thread.sleep(RECONNECT_DELAY_MS)
            }
        }
    }

    val ticker = Executors.newSingleThreadScheduledExecutor()
    ticker.scheduleAtFixedRate(
        { report(received, reconnects) },
        REPORT_EVERY_SECONDS,
        REPORT_EVERY_SECONDS,
        TimeUnit.SECONDS,
    )
    Thread.sleep(duration * 1000)
    report(received, reconnects)
    System.exit(0)
}

private fun report(received: AtomicLongArray, reconnects: AtomicLong) {
    val counts = (1 until received.length()).map { received.get(it) }
    println("received=${counts.sum()} consumersWithNone=${counts.count { it == 0L }} reconnects=${reconnects.get()}")
}

/**
 * Reads one stream until it ends or fails; returns the last event id seen, or [resumeFrom] if none.
 */
private fun readStream(client: HttpClient, uri: URI, resumeFrom: String?, onEvent: () -> Unit): String? {
    val builder = HttpRequest.newBuilder(uri).header("Accept", "text/event-stream")
    if (resumeFrom != null) builder.header("Last-Event-ID", resumeFrom)
    val request = builder.build()
    var lastId = resumeFrom
    var hasData = false
    try {
        val response = client.send(request, HttpResponse.BodyHandlers.ofLines())
        response.body().use { lines ->
            lines.forEach { line ->
                when {
                    line.startsWith("id:") -> lastId = line.removePrefix("id:").trim()

                    line.startsWith("data:") -> hasData = true

                    line.isEmpty() && hasData -> {
                        onEvent()
                        hasData = false
                    }
                }
            }
        }
    } catch (_: IOException) {
        // A dropped connection is the experiment; the caller reconnects.
    }
    return lastId
}
