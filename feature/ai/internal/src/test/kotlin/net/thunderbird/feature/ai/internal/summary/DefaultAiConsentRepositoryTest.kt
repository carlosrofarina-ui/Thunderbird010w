package net.thunderbird.feature.ai.internal.summary

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultAiConsentRepositoryTest {

    private val testSubject = DefaultAiConsentRepository(configStore = FakeAiConsentConfigStore())

    @Test
    fun `should have no consent by default`() = runTest {
        assertThat(testSubject.hasConsent("account-1")).isFalse()
    }

    @Test
    fun `should remember consent per account`() = runTest {
        // Act
        testSubject.grantConsent("account-1")

        // Assert
        assertThat(testSubject.hasConsent("account-1")).isTrue()
        assertThat(testSubject.hasConsent("account-2")).isFalse()
    }

    @Test
    fun `should keep earlier consents when another account consents`() = runTest {
        // Act
        testSubject.grantConsent("account-1")
        testSubject.grantConsent("account-2")

        // Assert
        assertThat(testSubject.hasConsent("account-1")).isTrue()
        assertThat(testSubject.hasConsent("account-2")).isTrue()
    }
}

private class FakeAiConsentConfigStore : AiConsentConfigStore {
    private val state = MutableStateFlow(AiConsentConfig())

    override val config: Flow<AiConsentConfig> = state

    override suspend fun update(transform: (AiConsentConfig?) -> AiConsentConfig) {
        state.value = transform(state.value)
    }

    override suspend fun clear() {
        state.value = AiConsentConfig()
    }
}
