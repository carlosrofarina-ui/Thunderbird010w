package net.thunderbird.feature.mail.message.subscription.internal

import net.thunderbird.feature.mail.message.subscription.SubscriptionHistoryStore
import net.thunderbird.feature.mail.message.subscription.SubscriptionRepository
import net.thunderbird.feature.mail.message.subscription.UnsubscribeSender
import net.thunderbird.feature.mail.message.subscription.navigation.SubscriptionsNavigation
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val featureSubscriptionModule = module {
    single<SubscriptionHistoryConfigStore> { DefaultSubscriptionHistoryConfigStore(provider = get()) }
    single<SubscriptionHistoryStore> { DefaultSubscriptionHistoryStore(configStore = get()) }
    single<SubscriptionsNavigation> { DefaultSubscriptionsNavigation() }
    viewModel {
        SubscriptionsViewModel(
            repository = get<SubscriptionRepository>(),
            sender = get<UnsubscribeSender>(),
            historyStore = get(),
        )
    }
}
