package labs.lab12

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.plugins.statuspages.StatusPages
import io.opentelemetry.api.common.AttributeKey
import io.opentelemetry.api.common.Attributes
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator
import io.opentelemetry.context.propagation.ContextPropagators
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter
import io.opentelemetry.instrumentation.jdbc.datasource.JdbcTelemetry
import io.opentelemetry.instrumentation.ktor.v3_0.KtorServerTelemetry
import io.opentelemetry.sdk.OpenTelemetrySdk
import io.opentelemetry.sdk.resources.Resource
import io.opentelemetry.sdk.trace.SdkTracerProvider
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor
import io.opentelemetry.sdk.trace.samplers.Sampler
import org.slf4j.bridge.SLF4JBridgeHandler
import javax.sql.DataSource

/**
 * The OpenTelemetry SDK for the service and the JDBC wrapper that shares it.
 *
 * @property sdk the SDK, also registered globally so the Logback MDC bridge finds the current span.
 */
class Telemetry(val sdk: OpenTelemetrySdk) {
    /**
     * Wraps [source] so every JDBC call becomes a span under the request span.
     */
    fun wrap(source: DataSource): DataSource = JdbcTelemetry.create(sdk).wrap(source)

    /**
     * Builds the SDK.
     */
    companion object {
        /**
         * Samples every request and exports to the OTLP/HTTP [endpoint].
         */
        fun create(endpoint: String): Telemetry {
            SLF4JBridgeHandler.removeHandlersForRootLogger()
            SLF4JBridgeHandler.install()
            val exporter = OtlpHttpSpanExporter.builder().setEndpoint(endpoint).build()
            val provider = SdkTracerProvider
                .builder()
                .setSampler(Sampler.alwaysOn())
                .setResource(
                    Resource.getDefault().merge(
                        Resource.create(Attributes.of(AttributeKey.stringKey("service.name"), "service")),
                    ),
                ).addSpanProcessor(BatchSpanProcessor.builder(exporter).build())
                .build()
            return Telemetry(
                OpenTelemetrySdk
                    .builder()
                    .setTracerProvider(provider)
                    .setPropagators(ContextPropagators.create(W3CTraceContextPropagator.getInstance()))
                    .buildAndRegisterGlobal(),
            )
        }
    }
}

/**
 * Installs the Ktor server tracing plugin and returns the telemetry for the database wrapper.
 *
 * The endpoint is the `otel.endpoint` config key.
 */
fun Application.installLab12(): Telemetry {
    val telemetry = Telemetry.create(environment.config.property("otel.endpoint").getString())
    monitor.subscribe(ApplicationStopped) { telemetry.sdk.close() }
    install(KtorServerTelemetry) { setOpenTelemetry(telemetry.sdk) }
    install(StatusPages) { duplicateKeyMapping() }
    return telemetry
}
