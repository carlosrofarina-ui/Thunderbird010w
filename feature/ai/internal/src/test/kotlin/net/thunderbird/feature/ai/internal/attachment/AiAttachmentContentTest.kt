package net.thunderbird.feature.ai.internal.attachment

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isTrue
import java.time.LocalDate
import kotlin.test.Test
import net.thunderbird.feature.ai.attachment.BoletoInfo
import net.thunderbird.feature.ai.attachment.BoletoKind
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Event
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Phase
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.State
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Warning

internal class AiAttachmentContentTest : ComposeTest() {

    private val boleto = BoletoInfo(
        kind = BoletoKind.BankSlip,
        beneficiary = "Enel",
        amountCents = 123456,
        dueDate = LocalDate.of(2026, 1, 10),
        linhaDigitavel = "34191234546789012345767890123457613220000123456",
        barcode = "34196132200001234561234567890123456789012345",
    )

    @Test
    fun `should show the summary and the file name`() {
        setContentWithTheme {
            AiAttachmentContent(
                state = State(phase = Phase.Done, summary = "• Conta de luz"),
                fileName = "boleto.pdf",
                onEvent = {},
                onClose = {},
                onCopyCode = {},
                onAddToCalendar = {},
            )
        }

        onNodeWithTag(AiAttachmentTestTags.SUMMARY).assertIsDisplayed()
    }

    @Test
    fun `should show the boleto and dispatch copy and calendar`() {
        val copied = mutableListOf<String>()
        val added = mutableListOf<BoletoInfo>()
        setContentWithTheme {
            AiAttachmentContent(
                state = State(phase = Phase.Done, boleto = boleto),
                fileName = "boleto.pdf",
                onEvent = {},
                onClose = {},
                onCopyCode = { copied.add(it) },
                onAddToCalendar = { added.add(it) },
            )
        }

        onNodeWithTag(AiAttachmentTestTags.COPY).assertIsDisplayed()
        onNodeWithTag(AiAttachmentTestTags.COPY).performClick()
        onNodeWithTag(AiAttachmentTestTags.ADD_CALENDAR).performClick()

        assertThat(copied).containsExactly("34191234546789012345767890123457613220000123456")
        assertThat(added).containsExactly(boleto)
    }

    @Test
    fun `should show the monthly limit warning`() {
        setContentWithTheme {
            AiAttachmentContent(
                state = State(phase = Phase.Idle, warning = Warning.MonthlyLimitReached, boleto = boleto),
                fileName = "boleto.pdf",
                onEvent = {},
                onClose = {},
                onCopyCode = {},
                onAddToCalendar = {},
            )
        }

        onNodeWithTag(AiAttachmentTestTags.WARNING).assertIsDisplayed()
    }

    @Test
    fun `should close the card`() {
        val events = mutableListOf<Event>()
        var closed = false
        setContentWithTheme {
            AiAttachmentContent(
                state = State(phase = Phase.Done, summary = "resumo"),
                fileName = "boleto.pdf",
                onEvent = { events.add(it) },
                onClose = { closed = true },
                onCopyCode = {},
                onAddToCalendar = {},
            )
        }

        onNodeWithTag(AiAttachmentTestTags.CLOSE).performClick()

        assertThat(events).containsExactly(Event.OnClose)
        assertThat(closed).isTrue()
    }
}
