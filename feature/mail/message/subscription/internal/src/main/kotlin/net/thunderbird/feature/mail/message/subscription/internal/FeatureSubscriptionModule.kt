package net.thunderbird.feature.mail.message.subscription.internal

import net.thunderbird.feature.mail.message.subscription.SubscriptionHistoryStore
import org.koin.dsl.module

val featureSubscriptionModule = module {
    single<SubscriptionHistoryConfigStore> { DefaultSubscriptionHistoryConfigStore(provider = get()) }
    single<SubscriptionHistoryStore> { DefaultSubscriptionHistoryStore(configStore = get()) }
}
