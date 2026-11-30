package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import org.junit.Test

class PendingBillsTest {

    private fun pending(id: String, recordedAt: Long) = PendingBillMessage(
        accountUuid = "acc",
        messageId = id,
        dateMillis = 0,
        reason = BillPrefilterReason.Keywords,
        recordedAtMillis = recordedAt,
    )

    @Test
    fun `prune should keep everything under the limit`() {
        val list = listOf(pending("a", 1), pending("b", 2))

        assertThat(PendingBills.prune(list, max = 5)).isEqualTo(list)
    }

    @Test
    fun `prune should drop the oldest recorded`() {
        val list = listOf(pending("a", 1), pending("b", 3), pending("c", 2))

        val result = PendingBills.prune(list, max = 2)

        assertThat(result.map { it.messageId }).containsExactly("b", "c")
    }
}
