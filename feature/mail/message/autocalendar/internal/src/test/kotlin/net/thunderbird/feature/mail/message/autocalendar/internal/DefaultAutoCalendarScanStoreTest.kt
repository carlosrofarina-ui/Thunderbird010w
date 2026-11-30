package net.thunderbird.feature.mail.message.autocalendar.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import kotlinx.coroutines.test.runTest
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import net.thunderbird.feature.mail.message.autocalendar.BillPrefilterReason
import net.thunderbird.feature.mail.message.autocalendar.EvaluatedMessages
import net.thunderbird.feature.mail.message.autocalendar.PendingBillMessage
import net.thunderbird.feature.mail.message.autocalendar.PendingBills
import org.junit.Test

class DefaultAutoCalendarScanStoreTest {

    private val backend = TestConfigBackend()
    private val testSubject = DefaultAutoCalendarScanStore(
        configStore = DefaultAutoCalendarScanConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
    )

    private fun pending(messageId: String, recordedAt: Long = 1, account: String = "acc") = PendingBillMessage(
        accountUuid = account,
        messageId = messageId,
        dateMillis = 1_700_000_000_000,
        reason = BillPrefilterReason.AllowedSender,
        recordedAtMillis = recordedAt,
    )

    @Test
    fun `should have no cursor and nothing pending at first`() = runTest {
        assertThat(testSubject.getCursor("acc")).isNull()
        assertThat(testSubject.getPending()).isEmpty()
    }

    @Test
    fun `should keep one cursor per account`() = runTest {
        testSubject.setCursor("a", 100)
        testSubject.setCursor("b", 200)
        testSubject.setCursor("a", 300)

        assertThat(testSubject.getCursor("a")).isEqualTo(300)
        assertThat(testSubject.getCursor("b")).isEqualTo(200)
    }

    @Test
    fun `should return what was stored, with special characters in the id`() = runTest {
        val stored = pending("folder:1/\"uid\",2\n")

        testSubject.addPending(stored)

        assertThat(testSubject.getPending()).containsExactly(stored)
    }

    @Test
    fun `should not add the same message twice`() = runTest {
        testSubject.addPending(pending("m1", recordedAt = 1))
        testSubject.addPending(pending("m1", recordedAt = 2))

        assertThat(testSubject.getPending()).hasSize(1)
        assertThat(testSubject.getPending().single().recordedAtMillis).isEqualTo(1)
    }

    @Test
    fun `should tell accounts apart`() = runTest {
        testSubject.addPending(pending("m1", account = "a"))
        testSubject.addPending(pending("m1", account = "b"))

        assertThat(testSubject.getPending()).hasSize(2)
    }

    @Test
    fun `should remove only the given message`() = runTest {
        testSubject.addPending(pending("m1"))
        testSubject.addPending(pending("m2"))

        testSubject.removePending("acc", "m1")

        assertThat(testSubject.getPending().map { it.messageId }).containsExactly("m2")
    }

    @Test
    fun `should keep the cursors when pending changes`() = runTest {
        testSubject.setCursor("acc", 42)

        testSubject.addPending(pending("m1"))
        testSubject.removePending("acc", "m1")

        assertThat(testSubject.getCursor("acc")).isEqualTo(42)
    }

    @Test
    fun `should not grow past the limit`() = runTest {
        repeat(PendingBills.MAX_PENDING + 5) { testSubject.addPending(pending("m$it", recordedAt = it.toLong())) }

        assertThat(testSubject.getPending()).hasSize(PendingBills.MAX_PENDING)
    }

    @Test
    fun `should remember evaluated messages without duplicates`() = runTest {
        testSubject.markEvaluated("acc", listOf("m1", "m2", "m1"), atMillis = 5)
        testSubject.markEvaluated("acc", listOf("m2", "m3"), atMillis = 6)

        val evaluated = testSubject.getEvaluated()
        assertThat(evaluated.map { it.messageId }).containsExactly("m1", "m2", "m3")
        assertThat(evaluated.first().evaluatedAtMillis).isEqualTo(5)
    }

    @Test
    fun `evaluated messages should not grow past the limit`() = runTest {
        testSubject.markEvaluated("acc", (1..EvaluatedMessages.MAX_EVALUATED + 5).map { "m$it" }, atMillis = 1)

        assertThat(testSubject.getEvaluated()).hasSize(EvaluatedMessages.MAX_EVALUATED)
    }

    @Test
    fun `codec should drop unreadable items instead of failing`() {
        assertThat(AutoCalendarScanCodec.decodePending("not json")).isEmpty()
        assertThat(AutoCalendarScanCodec.decodePending("[{\"account\":\"a\"},1,\"x\"]")).isEmpty()
        assertThat(AutoCalendarScanCodec.decodeEvaluated("[{\"account\":\"a\"},2]")).isEmpty()
        assertThat(AutoCalendarScanCodec.decodeCursors("not json")).isEmpty()
        assertThat(AutoCalendarScanCodec.decodeCursors("{\"a\":\"x\",\"b\":5}")).isEqualTo(mapOf("b" to 5L))
    }
}
