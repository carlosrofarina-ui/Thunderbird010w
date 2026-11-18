package net.thunderbird.feature.ai.internal

import kotlinx.coroutines.CoroutineDispatcher
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import okhttp3.OkHttpClient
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
                ConfigBackendProvider::class,
                OkHttpClient::class,
                CoroutineDispatcher::class,
                CopilotMailbox::class,
            ),
        )
    }
}
