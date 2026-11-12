package net.thunderbird.feature.ai.internal

<<<<<<< HEAD
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.internal.client.AiChatClient
import net.thunderbird.feature.ai.internal.client.OpenAiCompatibleChatClient
import net.thunderbird.feature.ai.internal.navigation.DefaultAiSettingsNavigation
import net.thunderbird.feature.ai.internal.settings.AiSettingsConfigStore
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AndroidKeystoreSecretCipher
import net.thunderbird.feature.ai.internal.settings.DefaultAiSettingsConfigStore
import net.thunderbird.feature.ai.internal.settings.DefaultAiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.SecretCipher
import net.thunderbird.feature.ai.internal.ui.AiSettingsViewModel
import net.thunderbird.feature.ai.navigation.AiSettingsNavigation
import okhttp3.OkHttpClient
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

private const val READ_TIMEOUT_SECONDS = 120L

=======
import net.thunderbird.feature.ai.AiFeatureAvailability
import org.koin.dsl.module

>>>>>>> origin/develop
val featureAiModule = module {
    factory<AiFeatureAvailability> {
        DefaultAiFeatureAvailability(featureFlagProvider = get())
    }
<<<<<<< HEAD

    single<SecretCipher> { AndroidKeystoreSecretCipher() }
    single<AiSettingsConfigStore> { DefaultAiSettingsConfigStore(provider = get()) }
    single<AiSettingsRepository> {
        DefaultAiSettingsRepository(configStore = get(), secretCipher = get())
    }

    single<AiChatClient> {
        OpenAiCompatibleChatClient(
            okHttpClient = OkHttpClient.Builder()
                .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build(),
            ioDispatcher = Dispatchers.IO,
        )
    }
    factory<AiTextGenerator> {
        DefaultAiTextGenerator(availability = get(), settingsRepository = get(), chatClient = get())
    }

    single<AiSettingsNavigation> { DefaultAiSettingsNavigation() }
    viewModel {
        AiSettingsViewModel(settingsRepository = get(), chatClient = get())
    }
=======
>>>>>>> origin/develop
}
