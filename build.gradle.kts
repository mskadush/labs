// Kotlin Gradle plugin is declared once here so every subproject shares one class loader for it.
// Subprojects apply kotlin("...") without a version.
plugins {
	kotlin("jvm") version "2.3.0" apply false
	kotlin("plugin.serialization") version "2.3.0" apply false
}
