package net.thunderbird.feature.mail.message.pin.internal

import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEmpty
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlinx.coroutines.test.runTest
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.testing.TestConfigBackend
import org.junit.Test

class DefaultPinnedMessageStoreTest {

    private val backend = TestConfigBackend()
    private val testSubject = DefaultPinnedMessageStore(
        configStore = DefaultPinnedMessageConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
    )

    @Test
    fun `should have nothing pinned at first`() = runTest {
        assertThat(testSubject.getPinnedKeys()).isEmpty()
        assertThat(testSubject.isPinned("#:a:b:c")).isFalse()
    }

    @Test
    fun `should remember pinned messages`() = runTest {
        // Act
        testSubject.setPinned("#:a:b:c", pinned = true)
        testSubject.setPinned("#:a:b:d", pinned = true)

        // Assert
        assertThat(testSubject.isPinned("#:a:b:c")).isTrue()
        assertThat(testSubject.getPinnedKeys()).containsExactlyInAnyOrder("#:a:b:c", "#:a:b:d")
    }

    @Test
    fun `should forget a message when it is unpinned`() = runTest {
        // Arrange
        testSubject.setPinned("#:a:b:c", pinned = true)
        testSubject.setPinned("#:a:b:d", pinned = true)

        // Act
        testSubject.setPinned("#:a:b:c", pinned = false)

        // Assert
        assertThat(testSubject.isPinned("#:a:b:c")).isFalse()
        assertThat(testSubject.getPinnedKeys()).containsExactlyInAnyOrder("#:a:b:d")
    }
}
