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
	implementation("io.ktor:ktor-server-status-pages:$ktorVersion")
	implementation("io.micrometer:micrometer-registry-prometheus")

	// Lab 5: Elasticsearch over REST (Ktor client) and the plain Kafka consumer that stands in for the ES sink.
	implementation("io.ktor:ktor-client-core:$ktorVersion")
	implementation("io.ktor:ktor-client-cio:$ktorVersion")
	implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:${libs.versions.serialization.get()}")
	implementation("org.apache.kafka:kafka-clients:${libs.versions.kafka.get()}")

	// Lab 12: Neo4j (12d) and ScyllaDB through the DataStax driver (12e); ClickHouse and pgvector need no new client.
	implementation("org.neo4j.driver:neo4j-java-driver:${libs.versions.neo4jDriver.get()}")
	implementation("com.datastax.oss:java-driver-core:${libs.versions.cassandraDriver.get()}")

	implementation("com.zaxxer:HikariCP:${libs.versions.hikari.get()}")
	implementation("org.flywaydb:flyway-core:${libs.versions.flyway.get()}")
	implementation("org.flywaydb:flyway-database-postgresql:${libs.versions.flyway.get()}")
	runtimeOnly("org.postgresql:postgresql:${libs.versions.postgres.get()}")
	runtimeOnly("ch.qos.logback:logback-classic:${libs.versions.logback.get()}")

	// Kotest assertions only: TestBalloon is the engine.
	testImplementation("de.infix.testBalloon:testBalloon-framework-core:${libs.versions.testballoon.get()}")
	testImplementation("io.kotest:kotest-assertions-core-jvm:${libs.versions.kotest.get()}")
	testImplementation("io.ktor:ktor-server-test-host:$ktorVersion")
	testImplementation("io.ktor:ktor-client-mock:$ktorVersion")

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
