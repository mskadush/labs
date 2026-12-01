package ai.finist.agent.api.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtFile

/**
 * Authorization decisions belong in services, not controllers.
 *
 * `@Guarded` on the handler is the controller's whole share of the decision; a deferred policy is
 * completed where the row is loaded, which is the service. A `require(...)` in a controller means either
 * the loaded row was passed up to the adapter, or the gate was bypassed — both undo the property that
 * the annotation alone tells you what an endpoint enforces.
 *
 * Single-file by design: this is the one authz check detekt can make reliably. Coverage of handlers, and
 * of policies that are gated but never completed, lives in AuthzBootScan and AuthzDebtFilter, which see
 * the running application rather than one file at a time.
 */
class NoAuthzDecisionInController(config: Config) : Rule(
    config,
    "Do not make an authorization decision in a controller; @Guarded gates it and the service completes it"
) {
    private var inController = false

    override fun visitKtFile(file: KtFile) {
        inController = file.name.endsWith("Controller.kt") ||
            file.name.endsWith("Route.kt") ||
            (file.name.endsWith("Routes.kt") && file.virtualFilePath.replace('\\', '/').contains("/inbound/http/")) ||
            file.name.endsWith("Handler.kt")
        super.visitKtFile(file)
    }

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        if (!inController) return
        val callee = expression.calleeExpression?.text ?: return
        if (callee != "require" && callee != "allows") return
        val receiver = expression.parent?.text.orEmpty()
        if (!receiver.contains("authzEngine") && !receiver.contains("AuthzEngine")) return
        report(
            Finding(
                Entity.from(expression),
                "Authorization decisions belong in the service; the controller declares @Guarded only"
            )
        )
    }
}
