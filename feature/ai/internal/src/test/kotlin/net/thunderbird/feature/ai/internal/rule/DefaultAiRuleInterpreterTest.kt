package net.thunderbird.feature.ai.internal.rule

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.mail.message.rule.RuleAction

class DefaultAiRuleInterpreterTest {

    @Test
    fun `should send only the rule text with the rules purpose`() = runTest {
        val generator = FakeRuleAiTextGenerator(
            listOf(
                AiTextResult.Delta("""{"senders":["a@b.com"],"action":"STAR"}"""),
                AiTextResult.Completed,
            ),
        )
        val testSubject = DefaultAiRuleInterpreter(textGenerator = generator)

        testSubject.interpret("marcar como estrela o que vier de a@b.com")

        val request = generator.requests.single()
        assertThat(request.purpose).isEqualTo(AiPurpose.Rules)
        assertThat(request.content).isEqualTo(null)
        assertThat(request.instruction.contains("marcar como estrela o que vier de a@b.com")).isEqualTo(true)
    }

    @Test
    fun `should return the parsed rule`() = runTest {
        val generator = FakeRuleAiTextGenerator(
            listOf(
                AiTextResult.Delta(
                    """{"subjectWords":["boleto"],"action":"MOVE","folder":"Financeiro"}""",
                ),
                AiTextResult.Completed,
            ),
        )
        val testSubject = DefaultAiRuleInterpreter(textGenerator = generator)

        val result = testSubject.interpret("boleto vai para Financeiro")

        val success = result as RuleInterpretation.Success
        assertThat(success.action).isEqualTo(RuleAction.MoveToFolder("Financeiro"))
    }

    @Test
    fun `should report a provider failure`() = runTest {
        val generator = FakeRuleAiTextGenerator(listOf(AiTextResult.Failed(AiError.Unauthorized)))
        val testSubject = DefaultAiRuleInterpreter(textGenerator = generator)

        val result = testSubject.interpret("qualquer regra")

        assertThat(result).isInstanceOf(RuleInterpretation.Failure::class)
        assertThat((result as RuleInterpretation.Failure).error).isEqualTo(AiError.Unauthorized)
    }

    @Test
    fun `should report an answer that cannot be understood`() = runTest {
        val generator = FakeRuleAiTextGenerator(listOf(AiTextResult.Delta("desculpe"), AiTextResult.Completed))
        val testSubject = DefaultAiRuleInterpreter(textGenerator = generator)

        assertThat(testSubject.interpret("qualquer regra")).isEqualTo(RuleInterpretation.NotUnderstood)
    }
}
