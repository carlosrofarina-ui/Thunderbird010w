package net.thunderbird.feature.ai.internal.rule

import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult

/**
 * Interprets the text the user wrote. Only that text leaves the device, so no account consent is needed.
 */
internal class DefaultAiRuleInterpreter(
    private val textGenerator: AiTextGenerator,
) : AiRuleInterpreter {

    override suspend fun interpret(text: String): RuleInterpretation {
        val answer = StringBuilder()
        var failure: AiError? = null
        textGenerator.generate(
            AiTextRequest(
                instruction = AiRulePrompt.build(text),
                content = null,
                purpose = AiPurpose.Rules,
            ),
        ).collect { result ->
            when (result) {
                is AiTextResult.Delta -> answer.append(result.text)
                AiTextResult.Completed -> Unit
                is AiTextResult.Failed -> failure = result.error
            }
        }

        val error = failure
        return if (error != null) {
            RuleInterpretation.Failure(error)
        } else {
            AiRuleParser.parse(answer.toString())
        }
    }
}
