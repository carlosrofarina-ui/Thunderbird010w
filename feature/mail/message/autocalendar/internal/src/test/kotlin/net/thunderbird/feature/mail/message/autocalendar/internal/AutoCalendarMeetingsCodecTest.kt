package net.thunderbird.feature.mail.message.autocalendar.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings
import net.thunderbird.feature.mail.message.autocalendar.BillPrefilterReason
import net.thunderbird.feature.mail.message.autocalendar.MeetingDetails
import net.thunderbird.feature.mail.message.autocalendar.MeetingKeys
import net.thunderbird.feature.mail.message.autocalendar.PendingBillMessage
import org.junit.Test

class AutoCalendarMeetingsCodecTest {

    private val meetingEntry = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "acc",
            messageId = MeetingKeys.entryKey("#:abc"),
            category = AutoCalendarCategory.Meetings,
            dueDate = LocalDate.of(2026, 12, 1),
            amountCents = null,
            issuer = "Alinhamento",
            meeting = MeetingDetails(
                startTime = LocalTime.of(15, 30),
                durationMinutes = 45,
                location = "Sala 3",
                uid = "uid-1@example.com",
                sequence = 2,
            ),
        ),
        status = AutoCalendarEntryStatus.Cancelled,
        eventId = null,
        updatedAtMillis = 5,
        sender = "Ana",
        subject = "Convite",
    )

    @Test
    fun `a meeting entry should survive a round trip`() {
        val decoded = AutoCalendarEntryCodec.decode(AutoCalendarEntryCodec.encode(listOf(meetingEntry)))

        assertThat(decoded).containsExactly(meetingEntry)
    }

    @Test
    fun `entries saved before meetings existed should still be read as bills`() {
        val old = """
            [{"account":"acc","message":"#:xyz","category":"bills","due":"2026-12-10","amount":12345,
            "issuer":"Enel","status":"Added","event":9,"updated":3,"sender":"Enel","subject":"Fatura"}]
        """.trimIndent()

        val entry = AutoCalendarEntryCodec.decode(old).single()

        assertThat(entry.category).isEqualTo(AutoCalendarCategory.BillsAndInvoices)
        assertThat(entry.candidate.meeting).isNull()
        assertThat(entry.candidate.amountCents).isEqualTo(12345L)
        assertThat(entry.status).isEqualTo(AutoCalendarEntryStatus.Added)
        assertThat(entry.eventId).isEqualTo(9L)
    }

    @Test
    fun `a bill should be written without meeting fields`() {
        val bill = meetingEntry.copy(
            candidate = meetingEntry.candidate.copy(
                category = AutoCalendarCategory.BillsAndInvoices,
                meeting = null,
                amountCents = 100,
            ),
        )

        val json = AutoCalendarEntryCodec.encode(listOf(bill))

        assertThat(json.contains("\"start\"")).isEqualTo(false)
        assertThat(AutoCalendarEntryCodec.decode(json).single().candidate.meeting).isNull()
    }

    @Test
    fun `a meeting without a readable start time is dropped`() {
        val broken = """
            [{"account":"acc","message":"m","category":"meetings","due":"2026-12-10","issuer":"X",
            "status":"Suggested","updated":3}]
        """.trimIndent()

        assertThat(AutoCalendarEntryCodec.decode(broken)).isEmpty()
    }

    @Test
    fun `an unknown category is dropped without losing the others`() {
        val mixed = """
            [{"account":"acc","message":"m","category":"taxes","due":"2026-12-10","issuer":"X","status":"Added",
            "updated":3},
            {"account":"acc","message":"n","category":"bills","due":"2026-12-10","issuer":"Y","status":"Added",
            "updated":3}]
        """.trimIndent()

        assertThat(AutoCalendarEntryCodec.decode(mixed).map { it.candidate.messageId }).containsExactly("n")
    }

    @Test
    fun `pending records saved before meetings existed should be read as bills`() {
        val old = """[{"account":"acc","message":"m1","date":10,"reason":"Keywords","recorded":11}]"""

        val pending = AutoCalendarScanCodec.decodePending(old).single()

        assertThat(pending.category).isEqualTo(AutoCalendarCategory.BillsAndInvoices)
        assertThat(pending.recordedAtMillis).isEqualTo(11L)
    }

    @Test
    fun `pending records should keep their category`() {
        val records = listOf(
            PendingBillMessage("acc", "m1", 10, BillPrefilterReason.Keywords, 11),
            PendingBillMessage(
                "acc",
                MeetingKeys.entryKey("m1"),
                10,
                BillPrefilterReason.AllowedSender,
                11,
                AutoCalendarCategory.Meetings,
            ),
        )

        val json = AutoCalendarScanCodec.encodePending(records)

        assertThat(AutoCalendarScanCodec.decodePending(json)).containsExactly(*records.toTypedArray())
        assertThat(json.split("\"category\"").size).isEqualTo(2)
    }

    @Test
    fun `an unknown pending category is dropped`() {
        val raw = """
            [{"account":"acc","message":"m1","date":10,"reason":"Keywords","recorded":11,"category":"taxes"}]
        """.trimIndent()

        assertThat(AutoCalendarScanCodec.decodePending(raw)).isEmpty()
    }

    @Test
    fun `settings should keep the meeting options`() = runTest {
        val backend = TestConfigBackend()
        val repository = DefaultAutoCalendarSettingsRepository(
            configStore = DefaultAutoCalendarSettingsConfigStore(
                provider = object : ConfigBackendProvider {
                    override fun provide(id: ConfigId): ConfigBackend = backend
                },
            ),
        )
        val saved = AutoCalendarSettings(
            categories = setOf(AutoCalendarCategory.BillsAndInvoices, AutoCalendarCategory.Meetings),
            meetingReminderMinutes = listOf(30, 10),
        )

        assertThat(repository.settings.first().categories)
            .containsExactly(AutoCalendarCategory.BillsAndInvoices)
        assertThat(repository.settings.first().meetingReminderMinutes).containsExactly(15)

        repository.update { saved }

        assertThat(repository.settings.first()).isEqualTo(saved)
    }

    @Test
    fun `an empty meeting reminder list stays empty`() = runTest {
        val backend = TestConfigBackend()
        val repository = DefaultAutoCalendarSettingsRepository(
            configStore = DefaultAutoCalendarSettingsConfigStore(
                provider = object : ConfigBackendProvider {
                    override fun provide(id: ConfigId): ConfigBackend = backend
                },
            ),
        )

        repository.update { it.copy(meetingReminderMinutes = emptyList()) }

        assertThat(repository.settings.first().meetingReminderMinutes).isEmpty()
    }
}
