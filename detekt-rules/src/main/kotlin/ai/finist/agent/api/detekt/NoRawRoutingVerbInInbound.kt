package ai.finist.agent.api.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtImportDirective

/**
 * Inbound routes are registered through the framework verbs, which take `Access` as a required argument.
 *
 * Importing Ktor's own `get`, `post`, `put`, `patch` or `delete` into a module's `inbound` package is the
 * way to register an endpoint with no access statement. The boot scan would catch it at startup; this
 * rule catches it at the import, in review.
 */
class NoRawRoutingVerbInInbound(config: Config) : Rule(
    config,
    "Register inbound routes with the framework verbs, which require Access; do not import Ktor's raw routing verbs"
) {
    override fun visitImportDirective(importDirective: KtImportDirective) {
        super.visitImportDirective(importDirective)
        val path = importDirective.containingKtFile.virtualFilePath.replace('\\', '/')
        if (!path.contains("/modules/") || !path.contains("/inbound/")) return
        val imported = importDirective.importedFqName?.asString() ?: return
        if (imported !in RAW_VERBS) return
        report(
            Finding(
                Entity.from(importDirective),
                "$imported registers a route without Access; import the framework verb from za.skadush.framework.http"
            )
        )
    }

    private companion object {
        val RAW_VERBS = setOf("get", "post", "put", "patch", "delete")
            .map { "io.ktor.server.routing.$it" }
            .toSet()
    }
}
