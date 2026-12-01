package net.thunderbird.feature.ai.internal.voice

import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlin.test.Test

internal class VoiceCommandParserTest {

    @Test
    fun `understands a dictated reply`() {
        assertThat(VoiceCommandParser.parse("responda que confirmo amanhã às 10"))
            .isEqualTo(VoiceCommand.Reply("confirmo amanhã às 10"))
    }

    @Test
    fun `keeps the dictated casing in the reply`() {
        assertThat(VoiceCommandParser.parse("Responda dizendo que vou chegar às 9"))
            .isEqualTo(VoiceCommand.Reply("vou chegar às 9"))
    }

    @Test
    fun `recognizes reading the important mail`() {
        listOf(
            "leia meus e-mails importantes",
            "ler meus emails importantes",
            "leia minhas mensagens importantes",
            "LEIA MEUS E-MAILS IMPORTANTES",
        ).forEach { text ->
            assertThat(VoiceCommandParser.parse(text)).isEqualTo(VoiceCommand.ReadImportant)
        }
    }

    @Test
    fun `recognizes the agenda question`() {
        listOf(
            "o que tenho hoje",
            "o que eu tenho hoje",
            "minha agenda de hoje",
            "quais são meus compromissos de hoje",
        ).forEach { text ->
            assertThat(VoiceCommandParser.parse(text)).isEqualTo(VoiceCommand.TodayAgenda)
        }
    }

    @Test
    fun `recognizes creating a task`() {
        assertThat(VoiceCommandParser.parse("crie uma tarefa comprar pão"))
            .isEqualTo(VoiceCommand.CreateTask("comprar pão"))
        assertThat(VoiceCommandParser.parse("criar tarefa: pagar boleto"))
            .isEqualTo(VoiceCommand.CreateTask("pagar boleto"))
        assertThat(VoiceCommandParser.parse("adicione uma tarefa para ligar para a Ana"))
            .isEqualTo(VoiceCommand.CreateTask("ligar para a Ana"))
    }

    @Test
    fun `a task without description stays a question`() {
        assertThat(VoiceCommandParser.parse("crie uma tarefa"))
            .isEqualTo(VoiceCommand.Question("crie uma tarefa"))
    }

    @Test
    fun `anything else stays a question with the original text`() {
        assertThat(VoiceCommandParser.parse("qual o resumo do e-mail da Ana?"))
            .isEqualTo(VoiceCommand.Question("qual o resumo do e-mail da Ana?"))
    }

    @Test
    fun `blank text stays a blank question`() {
        assertThat(VoiceCommandParser.parse("")).isEqualTo(VoiceCommand.Question(""))
        assertThat(VoiceCommandParser.parse("   ")).isEqualTo(VoiceCommand.Question("   "))
    }

    @Test
    fun `does not match a command inside another word`() {
        assertThat(VoiceCommandParser.parse("leiame isso"))
            .isEqualTo(VoiceCommand.Question("leiame isso"))
    }
}
