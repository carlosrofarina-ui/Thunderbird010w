package net.thunderbird.feature.mail.message.pin.internal

import net.thunderbird.feature.mail.message.pin.PinnedMessageStore
import org.koin.dsl.module

val featureMessagePinModule = module {
    single<PinnedMessageConfigStore> { DefaultPinnedMessageConfigStore(provider = get()) }
    single<PinnedMessageStore> { DefaultPinnedMessageStore(configStore = get()) }
}
