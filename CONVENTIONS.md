# Conventions

- **Service stack: Ktor (per ktor-plugin conventions), never Spring Boot.** Every lab's service code is Ktor.
- **Reference implementation:** `/workspace/skadush/git/finist-agent/develop` (read-only, never edit). Its `api` module is
  a Ktor service; `mock-model` and `load-harness` are smaller examples. Follow its `CONVENTIONS.md`, its
  `gradle/libs.versions.toml`, its detekt setup (`config/detekt/detekt.yml`, `:detekt-rules`) and its TestBalloon test
  shape. Where this repo differs from it, the README says so.
- Configuration: `application.conf`; non-secrets are literals, a secret is an env alias only (`${?DB_PASSWORD}`).
- Coroutine-native signatures; blocking JDBC runs on an injected IO dispatcher. Logging is WARN and ERROR only.
- Tests: TestBalloon, one `<Feature>UnitTest.kt` per feature. Lint: `./gradlew :service:detekt :service:detektMain`.
