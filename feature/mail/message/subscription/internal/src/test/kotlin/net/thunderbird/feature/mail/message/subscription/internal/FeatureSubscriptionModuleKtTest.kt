package net.thunderbird.feature.mail.message.subscription.internal

import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.feature.mail.message.subscription.SubscriptionRepository
import net.thunderbird.feature.mail.message.subscription.UnsubscribeSender
import org.junit.Test
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.test.KoinTest
import org.koin.test.verify.verify

class FeatureSubscriptionModuleKtTest : KoinTest {

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun `should have a valid di module`() {
        featureSubscriptionModule.verify(
            extraTypes = listOf(
                ConfigBackendProvider::class,
                SubscriptionRepository::class,
                UnsubscribeSender::class,
            ),
        )
    }
}
