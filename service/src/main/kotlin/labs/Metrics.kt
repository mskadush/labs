package labs

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.metrics.micrometer.MicrometerMetrics
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry

/**
 * Installs the Ktor Micrometer plugin on a Prometheus registry and returns the registry.
 *
 * Request timers appear as `ktor_http_server_requests_seconds_*` with a `route` tag; the histogram buckets are on
 * so `histogram_quantile` works in Grafana.
 */
fun Application.installMetrics(registry: PrometheusMeterRegistry = PrometheusMeterRegistry(PrometheusConfig.DEFAULT)) =
    registry.also { prometheus ->
        install(MicrometerMetrics) {
            this.registry = prometheus
            distributionStatisticConfig = DistributionStatisticConfig.builder().percentilesHistogram(true).build()
        }
    }
