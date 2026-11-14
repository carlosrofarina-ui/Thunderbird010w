package net.thunderbird.feature.mail.message.senderlogo.internal

import android.content.Context
import net.thunderbird.core.featureflag.FeatureFlagProvider
import org.junit.Test
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.test.KoinTest
import org.koin.test.verify.verify

class FeatureSenderLogoModuleKtTest : KoinTest {

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun `should have a valid di module`() {
        featureSenderLogoModule.verify(
            extraTypes = listOf(Context::class, FeatureFlagProvider::class),
        )
    }
}
