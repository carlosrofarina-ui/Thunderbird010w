package net.thunderbird.feature.mail.message.autocalendar.internal

import android.content.Context
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import org.junit.Test
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.test.KoinTest
import org.koin.test.verify.verify

class FeatureAutoCalendarModuleKtTest : KoinTest {

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun `should have a valid di module`() {
        featureAutoCalendarModule.verify(
            extraTypes = listOf(Context::class, ConfigBackendProvider::class),
        )
    }
}
