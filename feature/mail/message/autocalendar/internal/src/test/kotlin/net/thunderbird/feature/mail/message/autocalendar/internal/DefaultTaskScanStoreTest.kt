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
import net.thunderbird.feature.mail.message.autocalendar.PendingBillMessage
import org.junit.Test

class DefaultTaskScanStoreTest {

    private val backend = TestConfigBackend()
    private val testSubject = DefaultTaskScanStore(
        configStore = DefaultTaskScanConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
    )

    private fun pending(messageId: String, account: String = "acc") = PendingBillMessage(
        accountUuid = account,
        messageId = messageId,
        dateMillis = 1_700_000_000_000,
        reason = BillPrefilterReason.Keywords,
        recordedAtMillis = 1,
    )

    @Test
    fun `should start empty`() = runTest {
        assertThat(testSubject.getCursor("acc")).isNull()
        assertThat(testSubject.getPending()).isEmpty()
        assertThat(testSubject.getEvaluated()).isEmpty()
    }

    @Test
    fun `should keep one cursor per account`() = runTest {
        testSubject.setCursor("a", 100)
        testSubject.setCursor("b", 200)

        assertThat(testSubject.getCursor("a")).isEqualTo(100)
        assertThat(testSubject.getCursor("b")).isEqualTo(200)
    }

    @Test
    fun `should not record the same pending message twice`() = runTest {
        testSubject.addPending(pending("m1"))
        testSubject.addPending(pending("m1"))

        assertThat(testSubject.getPending()).hasSize(1)
    }

    @Test
    fun `should remove a pending message and mark it evaluated`() = runTest {
        testSubject.addPending(pending("m1"))

        testSubject.removePending("acc", "m1")
        testSubject.markEvaluated("acc", listOf("m1"), 5)

        assertThat(testSubject.getPending()).isEmpty()
        assertThat(testSubject.getEvaluated().map { it.messageId }).containsExactly("m1")
    }
}
