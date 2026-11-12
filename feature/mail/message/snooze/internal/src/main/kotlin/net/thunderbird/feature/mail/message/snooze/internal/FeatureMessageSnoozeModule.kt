package net.thunderbird.feature.mail.message.snooze.internal

import net.thunderbird.feature.mail.message.snooze.SnoozedMessageStore
import org.koin.dsl.module

val featureMessageSnoozeModule = module {
    single<SnoozedMessageConfigStore> { DefaultSnoozedMessageConfigStore(provider = get()) }
    single<SnoozedMessageStore> { DefaultSnoozedMessageStore(configStore = get()) }
}
