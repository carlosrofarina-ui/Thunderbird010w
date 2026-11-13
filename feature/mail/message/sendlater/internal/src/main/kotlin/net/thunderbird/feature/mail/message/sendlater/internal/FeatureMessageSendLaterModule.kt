package net.thunderbird.feature.mail.message.sendlater.internal

import net.thunderbird.feature.mail.message.sendlater.ScheduledSendStore
import org.koin.dsl.module

val featureMessageSendLaterModule = module {
    single<ScheduledSendConfigStore> { DefaultScheduledSendConfigStore(provider = get()) }
    single<ScheduledSendStore> { DefaultScheduledSendStore(configStore = get()) }
}
