package ai.finist.agent.api.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtParameter

/**
 * Properties on @Serializable config section classes (files under a /config/ path) must not carry default-value initializers.
 * Defaults in code mask failed config loads and missing application.conf entries.
 * Nullable types defaulting to null are allowed — they signal "may be absent" at the schema level.
 */
class NoConfigurationPropertiesDefaults(config: Config) : Rule(
    config,
    "@Serializable config fields must not have default values; put defaults in application.conf"
) {
    override fun visitClass(klass: KtClass) {
        super.visitClass(klass)

        // only audit @Serializable classes under a /config/ path — every other class is free to default
        val inConfigPath = klass.containingKtFile.virtualFilePath.replace('\\', '/').contains("/config/")
        val isConfigProps = inConfigPath && klass.annotationEntries.any { it.shortName?.asString() == "Serializable" }
        if (!isConfigProps) return

        // walk primary constructor properties — that's where the section is deserialized, so defaults here are the hazard
        val params = klass.primaryConstructorParameters
        for (param in params) {
            // skip non-property params (e.g. plain constructor args) — they aren't bound from config
            if (!param.hasValOrVar()) continue

            // require an explicit default to flag — no default means correct
            val defaultExpr = param.defaultValue ?: continue

            // allow nullable-typed defaults to null — this is the schema-level "may be absent" signal
            val isNullableNull = isNullableType(param) && defaultExpr.text == "null"
            if (isNullableNull) continue

            report(
                Finding(
                    Entity.from(param),
                    "Config property '${param.name}' has default '${defaultExpr.text}'; move the default to application.conf"
                )
            )
        }
    }

    private fun isNullableType(param: KtParameter): Boolean {
        // PSI exposes the declared type text directly — a trailing '?' is sufficient evidence of nullability here
        val typeText = param.typeReference?.text ?: return false
        return typeText.trimEnd().endsWith("?")
    }
}
