package net.thunderbird.feature.ai.internal

import net.thunderbird.core.featureflag.FeatureFlagProvider
import org.junit.Test
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.test.KoinTest
import org.koin.test.verify.verify

class FeatureAiModuleKtTest : KoinTest {

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun `should have a valid di module`() {
        featureAiModule.verify(
            extraTypes = listOf(
                FeatureFlagProvider::class,
            ),
        )
    }
}
