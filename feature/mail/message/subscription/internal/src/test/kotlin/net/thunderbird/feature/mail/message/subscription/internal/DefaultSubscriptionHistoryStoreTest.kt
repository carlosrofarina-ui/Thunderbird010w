package net.thunderbird.feature.mail.message.subscription.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import net.thunderbird.feature.mail.message.subscription.CancelledSubscription
import net.thunderbird.feature.mail.message.subscription.SubscriptionKey
import org.junit.Test

class DefaultSubscriptionHistoryStoreTest {

    private val backend = TestConfigBackend()
    private val testSubject = DefaultSubscriptionHistoryStore(
        configStore = DefaultSubscriptionHistoryConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
    )

    @Test
    fun `should list the newest cancellations first`() {
        testSubject.record(accountId = "one", address = "old@example.com", cancelledAtMillis = 10)
        testSubject.record(accountId = "one", address = "new@example.com", cancelledAtMillis = 20)

        assertThat(testSubject.all().map { it.address }).containsExactly("new@example.com", "old@example.com")
    }

    @Test
    fun `should replace the same sender instead of duplicating it`() {
        testSubject.record(accountId = "one", address = "News@Example.com", cancelledAtMillis = 10)
        testSubject.record(accountId = "one", address = "news@example.com", cancelledAtMillis = 20)

        assertThat(testSubject.all()).containsExactly(
            CancelledSubscription(
                key = SubscriptionKey.of("one", "news@example.com"),
                accountId = "one",
                address = "news@example.com",
                cancelledAtMillis = 20,
            ),
        )
    }

    @Test
    fun `should keep accounts apart`() {
        testSubject.record(accountId = "one", address = "news@example.com", cancelledAtMillis = 10)
        testSubject.record(accountId = "two", address = "news@example.com", cancelledAtMillis = 20)

        assertThat(testSubject.all().map { it.accountId }).containsExactly("two", "one")
    }

    @Test
    fun `should clear the whole history`() {
        testSubject.record(accountId = "one", address = "news@example.com", cancelledAtMillis = 10)

        testSubject.clear()

        assertThat(testSubject.all()).isEmpty()
    }

    @Test
    fun `should ignore broken stored data`() {
        assertThat(SubscriptionHistoryCodec.decode("not json")).isEmpty()
        assertThat(SubscriptionHistoryCodec.decode("""[{"key":"a","address":"b"}]""")).isEmpty()
    }

    @Test
    fun `should keep only the newest entries`() {
        repeat(MAX_HISTORY_ENTRIES + 5) { index ->
            testSubject.record(
                accountId = "one",
                address = "sender$index@example.com",
                cancelledAtMillis = index.toLong(),
            )
        }

        assertThat(testSubject.all().size).isEqualTo(MAX_HISTORY_ENTRIES)
        assertThat(testSubject.all().first().address).isEqualTo("sender${MAX_HISTORY_ENTRIES + 4}@example.com")
    }
}
