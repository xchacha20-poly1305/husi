package fr.husi.lint

import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

class HusiRuleSetProvider : RuleSetProvider {
    override val ruleSetId = RuleSetId("husi")

    override fun instance(): RuleSet = RuleSet(
        ruleSetId,
        listOf(
            ::NoFullyQualifiedName,
            ::PreferExplicitBackingField,
            ::PreferDurationOverload,
            ::PreferIfOrNull,
            ::NoPathStringConcatenation,
        ),
    )
}
