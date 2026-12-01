package net.thunderbird.feature.ai.internal.rule

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import assertk.assertions.isTrue
import kotlin.test.Test
import net.thunderbird.feature.mail.message.rule.RuleAction

class AiRuleParserTest {

    @Test
    fun `should read a move rule from plain JSON`() {
        val result = parse(
            """
            {"senders":["fornecedor.com"],"subjectWords":["boleto"],"semanticCategory":"boleto",
             "action":"MOVE","folder":"Financeiro"}
            """,
        )

        val success = result as RuleInterpretation.Success
        assertThat(success.conditions.senders).containsExactly("fornecedor.com")
        assertThat(success.conditions.subjectWords).containsExactly("boleto")
        assertThat(success.conditions.semanticCategory).isEqualTo("boleto")
        assertThat(success.action).isEqualTo(RuleAction.MoveToFolder("Financeiro"))
    }

    @Test
    fun `should read JSON inside a code block`() {
        val result = parse(
            """
            ```json
            {"subjectWords":["newsletter"],"action":"MARK_READ"}
            ```
            """,
        )

        val success = result as RuleInterpretation.Success
        assertThat(success.action).isEqualTo(RuleAction.MarkAsRead)
    }

    @Test
    fun `should read star and archive actions`() {
        assertThat(success(parse("""{"senders":["a@b.com"],"action":"STAR"}""")).action)
            .isEqualTo(RuleAction.Star)
        assertThat(success(parse("""{"senders":["a@b.com"],"action":"ARCHIVE"}""")).action)
            .isEqualTo(RuleAction.Archive)
    }

    @Test
    fun `should normalize and deduplicate the conditions`() {
        val result = parse(
            """
            {"senders":[" Fornecedor.com ","fornecedor.com",""],"subjectWords":["boleto"," boleto "],
             "action":"STAR"}
            """,
        )

        val success = result as RuleInterpretation.Success
        assertThat(success.conditions.senders).containsExactly("fornecedor.com")
        assertThat(success.conditions.subjectWords).containsExactly("boleto")
    }

    @Test
    fun `should accept a rule with only a semantic category`() {
        val result = parse("""{"semanticCategory":"nota fiscal","action":"MOVE","folder":"Financeiro"}""")

        assertThat(success(result).conditions.isUsable).isTrue()
    }

    @Test
    fun `should refuse invalid JSON`() {
        assertThat(parse("no json here")).isEqualTo(RuleInterpretation.NotUnderstood)
    }

    @Test
    fun `should refuse an unknown action`() {
        assertThat(parse("""{"senders":["a@b.com"],"action":"DELETE"}"""))
            .isEqualTo(RuleInterpretation.NotUnderstood)
    }

    @Test
    fun `should refuse a move without a folder`() {
        assertThat(parse("""{"senders":["a@b.com"],"action":"MOVE"}"""))
            .isEqualTo(RuleInterpretation.NotUnderstood)
        assertThat(parse("""{"senders":["a@b.com"],"action":"MOVE","folder":"  "}"""))
            .isEqualTo(RuleInterpretation.NotUnderstood)
    }

    @Test
    fun `should refuse a rule without any condition`() {
        assertThat(parse("""{"action":"STAR"}""")).isEqualTo(RuleInterpretation.NotUnderstood)
    }

    @Test
    fun `should ignore unknown fields`() {
        val result = parse("""{"senders":["a@b.com"],"action":"STAR","confidence":0.9}""")

        assertThat(success(result).action).isEqualTo(RuleAction.Star)
        assertThat(success(result).conditions.semanticCategory).isNull()
    }

    private fun parse(raw: String): RuleInterpretation = AiRuleParser.parse(raw)

    private fun success(result: RuleInterpretation): RuleInterpretation.Success {
        assertThat(result).isInstanceOf(RuleInterpretation.Success::class)
        return result as RuleInterpretation.Success
    }
}
