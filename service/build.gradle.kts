// The labs' one Ktor service. Shaped after finist-agent's :mock-model build (detekt, TestBalloon, application).
plugins {
	kotlin("jvm")
	application
	id("dev.detekt") version "2.0.0-alpha.2"
	id("de.infix.testBalloon") version "1.0.1-K2.3.0"
}

group = "labs.service"
version = libs.versions.app.get()

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

val ktorVersion = libs.versions.ktor.get()

dependencies {
	implementation(platform("io.micrometer:micrometer-bom:${libs.versions.micrometer.get()}"))

	implementation("io.ktor:ktor-server-netty:$ktorVersion")
	implementation("io.ktor:ktor-server-core:$ktorVersion")
	implementation("io.ktor:ktor-server-metrics-micrometer:$ktorVersion")
	implementation("io.micrometer:micrometer-registry-prometheus")

	implementation("com.zaxxer:HikariCP:${libs.versions.hikari.get()}")
	implementation("org.flywaydb:flyway-core:${libs.versions.flyway.get()}")
	implementation("org.flywaydb:flyway-database-postgresql:${libs.versions.flyway.get()}")
	runtimeOnly("org.postgresql:postgresql:${libs.versions.postgres.get()}")
	runtimeOnly("ch.qos.logback:logback-classic:${libs.versions.logback.get()}")

	// Lab 12: logs to Loki, traces to Tempo. The OTel BOM keeps api, sdk and the instrumentation on one release.
	implementation("io.ktor:ktor-server-status-pages:$ktorVersion")
	implementation(platform("io.opentelemetry:opentelemetry-bom:${libs.versions.otel.get()}"))
	implementation("io.opentelemetry:opentelemetry-sdk")
	implementation("io.opentelemetry:opentelemetry-exporter-otlp")
	implementation("io.opentelemetry.instrumentation:opentelemetry-ktor-3.0:${libs.versions.otelInstrumentation.get()}")
	implementation("io.opentelemetry.instrumentation:opentelemetry-jdbc:${libs.versions.otelInstrumentation.get()}")
	runtimeOnly("io.opentelemetry.instrumentation:opentelemetry-logback-mdc-1.0:${libs.versions.otelInstrumentation.get()}")
	// OTel logs export failures through JUL; the bridge routes them to Logback.
	implementation("org.slf4j:jul-to-slf4j:2.0.17")
	runtimeOnly("com.github.loki4j:loki-logback-appender:${libs.versions.loki4j.get()}")

	// Kotest assertions only: TestBalloon is the engine.
	testImplementation("de.infix.testBalloon:testBalloon-framework-core:${libs.versions.testballoon.get()}")
	testImplementation("io.kotest:kotest-assertions-core-jvm:${libs.versions.kotest.get()}")
	testImplementation("io.ktor:ktor-server-test-host:$ktorVersion")

	// config/detekt/detekt.yml carries a `custom` ruleset and a `ktlint` block; without both plugins on the
	// classpath detekt refuses the whole config rather than skipping those sections.
	detektPlugins(project(":detekt-rules"))
	detektPlugins("dev.detekt:detekt-rules-ktlint-wrapper:${libs.versions.detekt.get()}")
}

application {
	mainClass = "labs.ApplicationKt"
}

detekt {
	config.setFrom("$rootDir/config/detekt/detekt.yml")
	buildUponDefaultConfig = true
}

// `detekt` alone runs untyped and misses the rules that need a resolved classpath, so the typed
// task is what gates: same arrangement as finist-agent's modules.
tasks.named("check") {
	dependsOn(tasks.named("detektMain"))
}

tasks.withType<Test>().configureEach {
	useJUnitPlatform()
}
