package net.thunderbird.feature.mail.message.sendlater.internal

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import org.junit.Test

class DefaultScheduledSendStoreTest {

    private val backend = TestConfigBackend()
    private val testSubject = DefaultScheduledSendStore(
        configStore = DefaultScheduledSendConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
    )

    @Test
    fun `should not hold unknown messages`() {
        assertThat(testSubject.isHeld("a|<1@x>", nowMillis = 0)).isFalse()
    }

    @Test
    fun `should hold a message until its time`() {
        // Act
        testSubject.hold("a|<1@x>", untilMillis = 2_000)

        // Assert
        assertThat(testSubject.isHeld("a|<1@x>", nowMillis = 1_999)).isTrue()
        assertThat(testSubject.isHeld("a|<1@x>", nowMillis = 2_000)).isFalse()
    }

    @Test
    fun `should stop holding a released message`() {
        // Arrange
        testSubject.hold("a|<1@x>", untilMillis = 2_000)
        testSubject.hold("a|<2@x>", untilMillis = 2_000)

        // Act
        testSubject.release("a|<1@x>")

        // Assert
        assertThat(testSubject.isHeld("a|<1@x>", nowMillis = 0)).isFalse()
        assertThat(testSubject.isHeld("a|<2@x>", nowMillis = 0)).isTrue()
    }
}
