package ai.finist.agent.api.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression

/**
 * `publishEvent(...)`, `events.publish(...)` and `dispatcher.publish(...)` may only be called from an `outbound/events/<Feature>EventPublisher.kt`.
 *
 * CONVENTIONS.md §5: one publisher per feature, and it is the only file that touches
 * the event outbox. The rule exists because the codebase had drifted to eleven direct
 * call sites across five modules, which left nowhere to add a correlation id, an outbox, or a
 * retry without editing all eleven.
 */
class NoPublishEventOutsideEventPublisher(config: Config) : Rule(
    config,
    "publishEvent, events.publish and dispatcher.publish must only be called from a <Feature>EventPublisher"
) {
    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)

        if (!isPublishCall(expression)) return
        if (expression.containingKtFile.name.endsWith(PUBLISHER_SUFFIX)) return

        report(
            Finding(
                Entity.from(expression),
                "publishEvent belongs in a <Feature>EventPublisher under outbound/events/, not " +
                    "here; use that publisher instead (CONVENTIONS.md §5)."
            )
        )
    }

    // `publishEvent(..)` is the legacy publisher name, kept as a reintroduction guard; `publish(..)` counts only on the dispatcher receivers
    private fun isPublishCall(expression: KtCallExpression): Boolean {
        val name = expression.calleeExpression?.text
        if (name == PUBLISH_EVENT) return true
        if (name != PUBLISH) return false
        val receiver = (expression.parent as? KtDotQualifiedExpression)?.receiverExpression?.text ?: return false
        return DISPATCHER_RECEIVERS.any { receiver == it || receiver.endsWith(".$it") }
    }

    private companion object {
        const val PUBLISH_EVENT = "publishEvent"
        const val PUBLISH = "publish"
        val DISPATCHER_RECEIVERS = setOf("events", "dispatcher", "eventDispatcher")
        const val PUBLISHER_SUFFIX = "EventPublisher.kt"
    }
}
