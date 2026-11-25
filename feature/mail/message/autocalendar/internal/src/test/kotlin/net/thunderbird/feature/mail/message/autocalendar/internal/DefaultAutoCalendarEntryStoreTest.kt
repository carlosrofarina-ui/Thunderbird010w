package net.thunderbird.feature.mail.message.autocalendar.internal

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntries
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import org.junit.Test

class DefaultAutoCalendarEntryStoreTest {

    private val backend = TestConfigBackend()
    private val testSubject = DefaultAutoCalendarEntryStore(
        configStore = DefaultAutoCalendarEntryConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
    )

    private fun entry(
        messageId: String,
        status: AutoCalendarEntryStatus = AutoCalendarEntryStatus.Added,
        eventId: Long? = 10,
        amountCents: Long? = 9_990,
        updatedAtMillis: Long = 1,
    ) = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "acc",
            messageId = messageId,
            category = AutoCalendarCategory.BillsAndInvoices,
            dueDate = LocalDate.of(2026, 12, 10),
            amountCents = amountCents,
            issuer = "Enel \"Distribuição\", SA\nlinha 2",
        ),
        status = status,
        eventId = eventId,
        updatedAtMillis = updatedAtMillis,
    )

    @Test
    fun `should return nothing for an unknown message`() = runTest {
        assertThat(testSubject.get("acc", "m1")).isNull()
        assertThat(testSubject.getAll()).isEmpty()
    }

    @Test
    fun `should return what was stored, with special characters`() = runTest {
        val stored = entry("m1")

        testSubject.put(stored)

        assertThat(testSubject.get("acc", "m1")).isEqualTo(stored)
    }

    @Test
    fun `should keep entries without amount or event id`() = runTest {
        val stored = entry("m1", status = AutoCalendarEntryStatus.Suggested, eventId = null, amountCents = null)

        testSubject.put(stored)

        assertThat(testSubject.get("acc", "m1")).isEqualTo(stored)
    }

    @Test
    fun `should replace the entry of the same message instead of adding another`() = runTest {
        testSubject.put(entry("m1", status = AutoCalendarEntryStatus.Suggested, eventId = null))
        val updated = entry("m1", status = AutoCalendarEntryStatus.Added, eventId = 55, updatedAtMillis = 2)

        testSubject.put(updated)

        assertThat(testSubject.getAll()).hasSize(1)
        assertThat(testSubject.get("acc", "m1")).isEqualTo(updated)
    }

    @Test
    fun `should keep different messages apart`() = runTest {
        testSubject.put(entry("m1"))
        testSubject.put(entry("m2"))

        assertThat(testSubject.getAll()).hasSize(2)
    }

    @Test
    fun `should remove an entry`() = runTest {
        testSubject.put(entry("m1"))
        testSubject.put(entry("m2"))

        testSubject.remove("acc", "m1")

        assertThat(testSubject.get("acc", "m1")).isNull()
        assertThat(testSubject.getAll()).hasSize(1)
    }

    @Test
    fun `should not grow past the limit`() = runTest {
        repeat(AutoCalendarEntries.MAX_ENTRIES + 5) { index ->
            testSubject.put(entry("m$index", updatedAtMillis = index.toLong()))
        }

        val all = testSubject.getAll()

        assertThat(all).hasSize(AutoCalendarEntries.MAX_ENTRIES)
        assertThat(testSubject.get("acc", "m0")).isNull()
    }

    @Test
    fun `codec should drop broken data`() {
        assertThat(AutoCalendarEntryCodec.decode("not json")).isEmpty()
        assertThat(AutoCalendarEntryCodec.decode("""[{"account":"a"}]""")).isEmpty()
        assertThat(
            AutoCalendarEntryCodec.decode(
                """[{"account":"a","message":"m","category":"bills","due":"nope","status":"Added","updated":1}]""",
            ),
        ).isEmpty()
        assertThat(
            AutoCalendarEntryCodec.decode(
                """[{"account":"a","message":"m","category":"bills","due":"2026-12-10",""" +
                    """"status":"Weird","updated":1}]""",
            ),
        ).isEmpty()
    }
}
