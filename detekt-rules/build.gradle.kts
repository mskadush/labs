// Copied from finist-agent's :detekt-rules (the custom ruleset config/detekt/detekt.yml refers to), minus its tests.
plugins {
	kotlin("jvm")
}

dependencies {
	compileOnly("dev.detekt:detekt-api:2.0.0-alpha.2")
}
