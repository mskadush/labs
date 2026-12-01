package ai.finist.agent.api.detekt

import dev.detekt.api.RuleName
import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

class CustomRuleSetProvider : RuleSetProvider {
    override val ruleSetId = RuleSetId("custom")

    override fun instance(): RuleSet = RuleSet(
        ruleSetId,
        mapOf(
            RuleName("NoLogErrorOutsideGlobalExceptionHandler") to ::NoLogErrorOutsideGlobalExceptionHandler,
            RuleName("NoLogBeforeThrow") to ::NoLogBeforeThrow,
            RuleName("SingleLineKDoc") to ::SingleLineKDoc,
            RuleName("CommentLength") to ::CommentLength,
            RuleName("CommentWrap") to ::CommentWrap,
            RuleName("NoForbiddenExceptionTypes") to ::NoForbiddenExceptionTypes,
            RuleName("NoConfigurationPropertiesDefaults") to ::NoConfigurationPropertiesDefaults,
            RuleName("NoTemplatedExceptionMessage") to ::NoTemplatedExceptionMessage,
            RuleName("NoForbiddenStatusCodes") to ::NoForbiddenStatusCodes,
            RuleName("NoPublishEventOutsideEventPublisher") to ::NoPublishEventOutsideEventPublisher,
            RuleName("NoAuthzDecisionInController") to ::NoAuthzDecisionInController,
            RuleName("NoRawRoutingVerbInInbound") to ::NoRawRoutingVerbInInbound,
            RuleName("NoHandBuiltJson") to ::NoHandBuiltJson
        )
    )
}
