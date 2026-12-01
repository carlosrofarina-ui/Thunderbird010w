package net.thunderbird.feature.ai.internal.rule

import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions

sealed interface RuleInterpretation {
    data class Success(
        val conditions: RuleConditions,
        val action: RuleAction,
    ) : RuleInterpretation

    data class Failure(val error: AiError) : RuleInterpretation

    /** An answer that was empty, invalid or had no usable condition or action. */
    data object NotUnderstood : RuleInterpretation
}

/** Turns the text the user wrote into conditions and an action, without sending any message content. */
internal interface AiRuleInterpreter {
    suspend fun interpret(text: String): RuleInterpretation
}
