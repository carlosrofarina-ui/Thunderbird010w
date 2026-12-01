package net.thunderbird.feature.mail.message.signature.internal

import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.feature.mail.message.signature.SignatureAccountSource
import net.thunderbird.feature.mail.message.signature.SignatureAiSuggester
import org.junit.Test
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.test.KoinTest
import org.koin.test.verify.verify

class FeatureSignatureModuleKtTest : KoinTest {

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun `should have a valid di module`() {
        featureSignatureModule.verify(
            extraTypes = listOf(
                ConfigBackendProvider::class,
                SignatureAiSuggester::class,
                SignatureAccountSource::class,
            ),
        )
    }
}
