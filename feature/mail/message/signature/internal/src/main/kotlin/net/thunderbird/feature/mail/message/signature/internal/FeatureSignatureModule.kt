package net.thunderbird.feature.mail.message.signature.internal

import net.thunderbird.feature.mail.message.signature.SignatureAiSuggester
import net.thunderbird.feature.mail.message.signature.SignatureChip
import net.thunderbird.feature.mail.message.signature.SignatureComposer
import net.thunderbird.feature.mail.message.signature.SignatureStore
import net.thunderbird.feature.mail.message.signature.navigation.SignatureSettingsNavigation
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val featureSignatureModule = module {
    single<SignatureConfigStore> { DefaultSignatureConfigStore(provider = get()) }
    single<SignatureStore> { DefaultSignatureStore(configStore = get()) }
    single<SignatureComposer> {
        DefaultSignatureComposer(
            store = get(),
            aiSuggester = getOrNull<SignatureAiSuggester>(),
        )
    }
    single<SignatureChip> { DefaultSignatureChip() }
    single<SignatureSettingsNavigation> { DefaultSignatureSettingsNavigation() }
    viewModel {
        SignatureSettingsViewModel(
            accountSource = get(),
            store = get(),
            aiSuggester = getOrNull<SignatureAiSuggester>(),
        )
    }
}
