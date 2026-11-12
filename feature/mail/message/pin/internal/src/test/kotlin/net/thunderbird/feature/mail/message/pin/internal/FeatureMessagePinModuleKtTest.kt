package net.thunderbird.feature.mail.message.pin.internal

import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import org.junit.Test
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.test.KoinTest
import org.koin.test.verify.verify

class FeatureMessagePinModuleKtTest : KoinTest {

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun `should have a valid di module`() {
        featureMessagePinModule.verify(
            extraTypes = listOf(ConfigBackendProvider::class),
        )
    }
}
