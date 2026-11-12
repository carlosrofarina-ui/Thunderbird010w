package net.thunderbird.feature.mail.message.sendlater.internal

import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import org.junit.Test
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.test.KoinTest
import org.koin.test.verify.verify

class FeatureMessageSendLaterModuleKtTest : KoinTest {

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun `should have a valid di module`() {
        featureMessageSendLaterModule.verify(
            extraTypes = listOf(ConfigBackendProvider::class),
        )
    }
}
