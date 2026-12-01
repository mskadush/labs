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
	implementation("io.ktor:ktor-server-sse:$ktorVersion")
	implementation("io.lettuce:lettuce-core:${libs.versions.lettuce.get()}")
	implementation("io.micrometer:micrometer-registry-prometheus")

	implementation("com.zaxxer:HikariCP:${libs.versions.hikari.get()}")
	implementation("org.flywaydb:flyway-core:${libs.versions.flyway.get()}")
	implementation("org.flywaydb:flyway-database-postgresql:${libs.versions.flyway.get()}")
	runtimeOnly("org.postgresql:postgresql:${libs.versions.postgres.get()}")
	runtimeOnly("ch.qos.logback:logback-classic:${libs.versions.logback.get()}")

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

// Lab 9 load generator: a plain main in the test sources, run with -Plab9Args="connections=5000 consumers=4000".
tasks.register<JavaExec>("lab9Client") {
	classpath = sourceSets["test"].runtimeClasspath
	mainClass = "labs.lab9.Lab9ClientKt"
	args = (findProperty("lab9Args") as String? ?: "").split(" ").filter { it.isNotBlank() }
}
